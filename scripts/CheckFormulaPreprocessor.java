import com.mathhelp.app.ocr.FormulaPreprocessor;
import com.mathhelp.app.ocr.GrayImage;
import java.util.Arrays;

/**
 * Runs the compiled production Kotlin preprocessor on a desktop JVM.
 * Classpath: app/build/tmp/kotlin-classes/debug plus kotlin-stdlib.
 */
class CheckFormulaPreprocessor {
    public static void main(String[] args) {
        var processor = new FormulaPreprocessor(672, 192, 32, .7931f, .1738f);
        float[] blank = new float[64 * 64];
        Arrays.fill(blank, 255f);
        boolean rejected = false;
        try {
            processor.initial(new GrayImage(64, 64, blank));
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "blank image must be rejected");
        float[] ink = new float[100 * 50];
        Arrays.fill(ink, 255f);
        for (int y = 10; y < 30; y++) {
            for (int x = 20; x < 80; x++) ink[y * 100 + x] = 0f;
        }
        var padded = processor.initial(new GrayImage(100, 50, ink));
        require(padded.getWidth() == 64 && padded.getHeight() == 32, "crop and stride");
        float[] tensor = processor.tensor(padded);
        require(Math.abs(tensor[0] - (0f - .7931f) / .1738f) < .001f, "black normalization");
        require(Math.abs(tensor[tensor.length - 1] - (1f - .7931f) / .1738f) < .001f, "white normalization");
        float[] inverted = new float[ink.length];
        for (int i = 0; i < ink.length; i++) inverted[i] = 255f - ink[i];
        var restored = processor.initial(new GrayImage(100, 50, inverted));
        require(Arrays.equals(restored.getPixels(), padded.getPixels()), "dark-background inversion");
        float[] large = new float[1800 * 600];
        Arrays.fill(large, 255f);
        for (int y = 50; y < 550; y++) {
            for (int x = 20; x < 1780; x++) {
                if (x % 20 < 10) large[y * 1800 + x] = 0f;
            }
        }
        var fitted = processor.initial(new GrayImage(1800, 600, large));
        var aligned = processor.iteration(fitted, fitted.getWidth(), fitted.getHeight());
        require(aligned.getWidth() <= 672 && aligned.getHeight() <= 192, "maximum size");
        require(aligned.getWidth() % 32 == 0 && aligned.getHeight() % 32 == 0, "32-pixel alignment");
        for (float v : processor.tensor(aligned)) require(Float.isFinite(v), "finite tensor");
        System.out.println("PASS: production Kotlin preprocessor: blank, crop, padding, polarity, normalization, size limits");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
