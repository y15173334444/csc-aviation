package io.github.y15173334444.csc_aviation.client;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** 不启动客户端即可检查航空横幅的帧。 / Check the Aviation banner frames without a game client. */
class AviationBannerTest {
    private static final String BANNER = "/assets/csc_aviation/textures/gui/sprites/banner.png";

    @Test
    void bannerHasDistinctFullWidthAnimationFrames() throws IOException {
        try (var png = getClass().getResourceAsStream(BANNER);
             var metadata = getClass().getResourceAsStream(BANNER + ".mcmeta")) {
            assertNotNull(png, BANNER);
            assertNotNull(metadata, BANNER + ".mcmeta");
            var image = ImageIO.read(png);
            assertNotNull(image, BANNER);
            var animation = JsonParser.parseReader(new InputStreamReader(metadata, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("animation");
            assertNotNull(animation);
            int width = image.getWidth();
            int height = animation.get("height").getAsInt();
            assertEquals(162, width);
            if (animation.has("width")) assertEquals(width, animation.get("width").getAsInt());
            assertEquals(18, height);
            assertEquals(0, image.getHeight() % height);
            int frames = image.getHeight() / height;
            assertTrue(frames > 1, "Expected multiple frames");
            var first = image.getRGB(0, 0, width, height, null, 0, width);
            assertTrue(IntStream.range(1, frames).anyMatch(i ->
                !Arrays.equals(first, image.getRGB(0, i * height, width, height, null, 0, width))),
                "All banner frames are identical");
        }
    }
}
