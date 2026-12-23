package io.github.hazelcaffe.endermcp.game;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.hazelcaffe.endermcp.tool.ToolException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** Turns the IDs and tags that the AI writes into game objects, with helpful errors for ones that don't exist. */
public final class Ids {
    private Ids() {}

    /** Several alternatives. Keeps the text it was made from, for progress messages. */
    public record Matcher<T>(String label, Predicate<T> test) implements Predicate<T> {
        @Override public boolean test(T t) { return test.test(t); }
    }

    public static Item item(String text) throws ToolException { return find(BuiltInRegistries.ITEM, text, "item"); }

    public static EntityType<?> entityType(String text) throws ToolException {
        return find(BuiltInRegistries.ENTITY_TYPE, text, "entity type");
    }

    public static <T> T find(Registry<T> registry, String text, String what) throws ToolException {
        ResourceLocation id = parse(text);
        if (!registry.containsKey(id)) throw unknown(registry, text, what);
        return registry.get(id);
    }

    /** Accepts {@code minecraft:stone}, {@code stone} and sloppy forms such as {@code Iron Ore}. */
    public static ResourceLocation parse(String text) throws ToolException {
        ResourceLocation id = ResourceLocation.tryParse(text.trim().toLowerCase(Locale.ROOT).replace(' ', '_'));
        if (id == null) throw new ToolException("'" + text + "' is not a valid ID. IDs look like minecraft:iron_ore.");
        return id;
    }

    /** Matches items by ID or {@code #tag}. */
    public static Matcher<ItemStack> items(List<String> specs) throws ToolException {
        List<Predicate<ItemStack>> any = new ArrayList<>();
        for (String spec : specs) {
            if (spec.trim().startsWith("#")) {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, parse(spec.trim().substring(1)));
                requireTag(BuiltInRegistries.ITEM, tag, spec);
                any.add(s -> s.is(tag));
            } else {
                Item item = item(spec);
                any.add(s -> s.is(item));
            }
        }
        return new Matcher<>(String.join(" or ", specs), anyOf(any));
    }

    /** Matches entities by type ID or {@code #tag}. */
    public static Matcher<Entity> entities(List<String> specs) throws ToolException {
        List<Predicate<Entity>> any = new ArrayList<>();
        for (String spec : specs) {
            if (spec.trim().startsWith("#")) {
                TagKey<EntityType<?>> tag = TagKey.create(Registries.ENTITY_TYPE, parse(spec.trim().substring(1)));
                requireTag(BuiltInRegistries.ENTITY_TYPE, tag, spec);
                any.add(e -> e.getType().is(tag));
            } else {
                EntityType<?> type = entityType(spec);
                any.add(e -> e.getType() == type);
            }
        }
        return new Matcher<>(String.join(" or ", specs), anyOf(any));
    }

    /** Matches blocks by ID or {@code #tag}, each with optional properties such as {@code minecraft:wheat[age=7]}. */
    public static Matcher<BlockState> blocks(List<String> specs) throws ToolException {
        List<Predicate<BlockState>> any = new ArrayList<>();
        for (String spec : specs) any.add(block(spec));
        return new Matcher<>(String.join(" or ", specs), anyOf(any));
    }

    private static Predicate<BlockState> block(String spec) throws ToolException {
        String text = spec.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        int bracket = text.indexOf('[');
        String name = bracket < 0 ? text : text.substring(0, bracket);
        if (name.startsWith("#")) requireTag(BuiltInRegistries.BLOCK, TagKey.create(Registries.BLOCK, parse(name.substring(1))), name);
        else find(BuiltInRegistries.BLOCK, name, "block");
        try {
            return BlockStateParser.parseForTesting(BuiltInRegistries.BLOCK.asLookup(), text, false).map(
                    exact -> state -> state.is(exact.blockState().getBlock())
                            && exact.properties().entrySet().stream().allMatch(e -> state.getValue(e.getKey()).equals(e.getValue())),
                    tag -> state -> state.is(tag.tag()) && hasProperties(state, tag.vagueProperties()));
        } catch (CommandSyntaxException e) {
            throw new ToolException("Can't read block '" + spec + "': " + e.getMessage());
        }
    }

    private static boolean hasProperties(BlockState state, Map<String, String> wanted) {
        for (Map.Entry<String, String> e : wanted.entrySet()) {
            Property<?> p = state.getBlock().getStateDefinition().getProperty(e.getKey());
            if (p == null || !Describe.value(state, p).equals(e.getValue())) return false;
        }
        return true;
    }

    private static <T> Predicate<T> anyOf(List<Predicate<T>> list) {
        if (list.size() == 1) return list.getFirst();
        return x -> {
            for (Predicate<T> p : list) if (p.test(x)) return true;
            return false;
        };
    }

    private static <T> void requireTag(Registry<T> registry, TagKey<T> tag, String text) throws ToolException {
        if (registry.getTag(tag).isPresent()) return;
        List<String> close = suggest(registry.getTagNames().map(TagKey::location).toList(), tag.location().getPath());
        throw new ToolException("Unknown tag '" + text + "'." + (close.isEmpty() ? " Use search_registry to find tags."
                : " Did you mean " + String.join(", ", close.stream().map(s -> "#" + s).toList()) + "?"));
    }

    private static ToolException unknown(Registry<?> registry, String text, String what) {
        String path = text.toLowerCase(Locale.ROOT).replace(' ', '_');
        List<String> close = suggest(registry.keySet(), path.substring(path.indexOf(':') + 1));
        return new ToolException("Unknown " + what + " '" + text + "'." + (close.isEmpty() ? " Use search_registry to find IDs."
                : " Did you mean " + String.join(", ", close) + "?"));
    }

    /** The five IDs most like the given path: ones that contain it or its words, or differ by a typo. */
    static List<String> suggest(Iterable<ResourceLocation> ids, String path) {
        record Scored(String id, int score) {}
        List<Scored> found = new ArrayList<>();
        String[] words = path.split("[_/.\\-]+");
        for (ResourceLocation id : ids) {
            String p = id.getPath();
            int score = Integer.MAX_VALUE;
            if (p.equals(path)) score = 0;
            else if (path.length() >= 3 && p.contains(path)) score = 10 + p.length() - path.length();
            else if (Math.abs(p.length() - path.length()) <= 2 && distance(p, path) <= 2) score = 5 + distance(p, path);
            else {
                int hits = 0;
                for (String w : words) if (w.length() >= 3 && p.contains(w)) hits++;
                if (hits > 0 && hits >= words.length - 1) score = 100 - 10 * hits + p.length();
            }
            if (score != Integer.MAX_VALUE) found.add(new Scored(id.toString(), score));
        }
        return found.stream().sorted(Comparator.comparingInt(Scored::score).thenComparing(Scored::id)).limit(5).map(Scored::id).toList();
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int next = Math.min(Math.min(row[j], row[j - 1]) + 1, diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diagonal = row[j];
                row[j] = next;
            }
        }
        return row[b.length()];
    }
}
