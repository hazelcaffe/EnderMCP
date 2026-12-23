package io.github.hazelcaffe.endermcp.game;

import net.minecraft.client.gui.Font;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** Records the text that screens draw in one frame, with positions. That works for custom screens that have no widgets. */
public final class TextCapture {
    private static final int MAX_PIECES = 2000;

    /** One drawn piece of text, in GUI coordinates of its top left corner. */
    public record Piece(String text, double x, double y, double width) {}

    private static TextCapture active;
    private static boolean recording;

    private final AtomicReference<CompletableFuture<List<Piece>>> wanted = new AtomicReference<>();
    private final List<Piece> pieces = new ArrayList<>();

    /** The text of the next frame that is drawn from now on. */
    public CompletableFuture<List<Piece>> next() {
        active = this;
        return wanted.updateAndGet(f -> f != null ? f : new CompletableFuture<>());
    }

    public static boolean isRecording() { return recording; }

    public static void enterScreen() { if (active != null && active.wanted.get() != null) recording = true; }

    public static void leaveScreen() { recording = false; }

    public static void add(Font font, String text, float x, float y, Matrix4f pose) {
        if (text.isBlank() || active.pieces.size() >= MAX_PIECES) return;
        Vector3f p = pose.transformPosition(x, y, 0, new Vector3f());
        double scale = Math.hypot(pose.m00(), pose.m01());
        active.pieces.add(new Piece(text, p.x, p.y, font.width(text) * scale));
    }

    /** Called when the whole frame has been drawn. */
    public void onFrame() {
        CompletableFuture<List<Piece>> f = wanted.getAndSet(null);
        if (f == null) return;
        f.complete(join(pieces));
        pieces.clear();
    }

    /** Puts words back together that were drawn one after the other on the same line. */
    static List<Piece> join(List<Piece> in) {
        List<Piece> out = new ArrayList<>();
        for (Piece p : in) {
            Piece last = out.isEmpty() ? null : out.getLast();
            if (last != null && Math.abs(last.y - p.y) < 0.5 && Math.abs(last.x + last.width - p.x) < 1.5)
                out.set(out.size() - 1, new Piece(last.text + p.text, last.x, last.y, last.width + p.width));
            else out.add(p);
        }
        return out;
    }
}
