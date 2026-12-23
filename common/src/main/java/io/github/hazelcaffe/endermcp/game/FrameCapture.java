package io.github.hazelcaffe.endermcp.game;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** Copies the next finished frame. Only the copy happens on the client thread; shrinking and encoding don't. */
public final class FrameCapture {
    /** A frame as 0xRRGGBB pixels. */
    public record Frame(int[] rgb, int width, int height) {}

    private final AtomicReference<CompletableFuture<Frame>> wanted = new AtomicReference<>();

    /** The next frame that is drawn from now on. */
    public CompletableFuture<Frame> next() {
        return wanted.updateAndGet(f -> f != null ? f : new CompletableFuture<>());
    }

    /** Called on the render thread when the whole frame, with screens and the HUD, has been drawn. */
    public void onFrame(Minecraft mc) {
        CompletableFuture<Frame> future = wanted.getAndSet(null);
        if (future == null) return;
        //#if MC >= 1.21.5
        //$$ // The picture comes some frames later.
        //$$ try { Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> finish(image, future)); } catch (Throwable t) { future.completeExceptionally(t); }
        //#else
        try {
            finish(Screenshot.takeScreenshot(mc.getMainRenderTarget()), future);
        } catch (Throwable t) {
            future.completeExceptionally(t);
        }
        //#endif
    }

    private static void finish(NativeImage picture, CompletableFuture<Frame> future) {
        try (NativeImage image = picture) {
            int[] px = image.getPixelsRGBA();
            // Red is in the lowest byte here.
            for (int i = 0; i < px.length; i++) px[i] = (px[i] & 0xFF) << 16 | px[i] & 0xFF00 | px[i] >> 16 & 0xFF;
            future.complete(new Frame(px, image.getWidth(), image.getHeight()));
        } catch (Throwable t) {
            future.completeExceptionally(t);
        }
    }

    /** Shrinks by averaging, so thin text stays readable. */
    public static Frame shrink(Frame f, int width, int height) {
        if (f.width <= width && f.height <= height) return f;
        int[] out = new int[width * height];
        for (int y = 0; y < height; y++) {
            int y0 = (int) ((long) y * f.height / height), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * f.height / height));
            for (int x = 0; x < width; x++) {
                int x0 = (int) ((long) x * f.width / width), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * f.width / width));
                int r = 0, g = 0, b = 0, n = (y1 - y0) * (x1 - x0);
                for (int sy = y0; sy < y1; sy++)
                    for (int sx = x0; sx < x1; sx++) {
                        int p = f.rgb[sy * f.width + sx];
                        r += p >> 16 & 0xFF;
                        g += p >> 8 & 0xFF;
                        b += p & 0xFF;
                    }
                out[y * width + x] = r / n << 16 | g / n << 8 | b / n;
            }
        }
        return new Frame(out, width, height);
    }

    public static byte[] jpeg(Frame f) throws IOException {
        BufferedImage image = new BufferedImage(f.width, f.height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, f.width, f.height, f.rgb, 0, f.width);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(200_000);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.88f);
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
