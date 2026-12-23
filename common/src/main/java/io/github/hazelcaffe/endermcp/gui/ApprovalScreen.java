package io.github.hazelcaffe.endermcp.gui;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.function.Consumer;

/**
 * Asks the player to approve one exact command. Everything except a deliberate mouse click on "Allow once" means no:
 * Escape, the panic key, closing the screen or running out of time.
 */
public final class ApprovalScreen extends Screen implements ProtectedScreen {
    /** "Allow" can't be clicked at first, so a click meant for the game can't land on it. */
    private static final long GUARD_MS = 1000;
    private static final int BOX_WIDTH = 320;

    private final Screen previous;
    private final String client;
    private final String command;
    private final Consumer<Boolean> answer;
    private final long openedAt = Util.getMillis();
    private final long deadline;
    private boolean answered;
    private Button allow;
    private List<FormattedCharSequence> commandLines = List.of();
    private int boxTop;
    private int boxHeight;

    public ApprovalScreen(Screen previous, String client, String command, long timeoutMs, Consumer<Boolean> answer) {
        super(Component.translatable("endermcp.approval.title"));
        this.previous = previous;
        this.client = client;
        this.command = command;
        this.answer = answer;
        this.deadline = openedAt + timeoutMs;
    }

    @Override
    protected void init() {
        int boxWidth = boxWidth();
        commandLines = font.split(Component.literal("/" + command), boxWidth - 24);
        boxHeight = 96 + commandLines.size() * 10;
        boxTop = Math.max(8, (height - boxHeight) / 2);
        int y = boxTop + boxHeight - 28;
        int w = (boxWidth - 36) / 2;
        int left = (width - boxWidth) / 2 + 12;
        addRenderableWidget(Button.builder(Component.translatable("endermcp.approval.deny"), b -> finish(false)).bounds(left, y, w, 20).build());
        allow = addRenderableWidget(Button.builder(Component.translatable("endermcp.approval.allow"), b -> finish(true)).bounds(left + w + 12, y, w, 20).build());
        updateAllow();
    }

    private int boxWidth() { return Math.min(BOX_WIDTH, width - 16); }

    private void updateAllow() { allow.active = Util.getMillis() - openedAt >= GUARD_MS; }

    @Override
    public void tick() {
        updateAllow();
        if (Util.getMillis() >= deadline) finish(false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        //#if MC < 1.20.2
        //$$ renderBackground(g);
        //#endif
        super.render(g, mouseX, mouseY, partialTick);
        int left = (width - boxWidth()) / 2 + 12;
        int y = boxTop + 12;
        g.drawString(font, title, left, y, 0xFFFFD166);
        g.drawString(font, Component.translatable("endermcp.approval.client", client), left, y + 14, 0xFFB8C0CC);
        int cy = y + 32;
        g.fill(left - 4, cy - 4, left + boxWidth() - 20, cy + commandLines.size() * 10 + 2, 0xFF000000);
        for (FormattedCharSequence line : commandLines) {
            g.drawString(font, line, left, cy, 0xFFFFFFFF, false);
            cy += 10;
        }
        long seconds = Math.max(0, (deadline - Util.getMillis() + 999) / 1000);
        g.drawString(font, Component.translatable("endermcp.approval.timeout", seconds), left, cy + 8, 0xFFB8C0CC);
    }

    @Override
    //#if MC >= 1.20.2
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
    //#else
    //$$ public void renderBackground(GuiGraphics g) {
    //$$     super.renderBackground(g);
    //#endif
        int left = (width - boxWidth()) / 2;
        g.fill(left - 1, boxTop - 1, left + boxWidth() + 1, boxTop + boxHeight + 1, 0xFFFFD166);
        g.fill(left, boxTop, left + boxWidth(), boxTop + boxHeight, 0xFF1B1F27);
    }

    /** Only Escape does anything. Enter, Space and Tab can't reach "Allow", so typing never approves a command. */
    @Override
    //#if MC >= 1.21.9
    //$$ public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
    //$$     int key = event.key();
    //#else
    public boolean keyPressed(int key, int scanCode, int modifiers) {
    //#endif
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) finish(false);
        return true;
    }

    /** A new screen, a disconnect or anything else that replaces this one counts as "deny". */
    @Override
    public void removed() {
        if (!answered) {
            answered = true;
            answer.accept(false);
        }
    }

    /** Answers and goes back to whatever was open before. */
    public void finish(boolean allowed) {
        if (answered) return;
        answered = true;
        answer.accept(allowed);
        if (minecraft != null && minecraft.screen == this) minecraft.setScreen(minecraft.level == null ? null : previous);
    }
}
