package io.github.hazelcaffe.endermcp.version;

import io.github.hazelcaffe.endermcp.mixin.TooltipAccessor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Tooltips of buttons have a title and several paragraphs since 26.4. */
public final class Tooltips {
    private Tooltips() {}

    public static Component message(Tooltip tooltip) {
        TooltipAccessor t = (TooltipAccessor) tooltip;
        MutableComponent all = Component.empty();
        if (t.endermcp$title() != null) all.append(t.endermcp$title());
        for (Component line : t.endermcp$messages()) all.append(all.getSiblings().isEmpty() ? "" : "\n").append(line);
        return all;
    }
}
