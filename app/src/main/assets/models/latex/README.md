# Bundled formula OCR model

RapidLaTeXOCR ONNX release v0.0.0, assets updated December 7, 2023.
Source: https://github.com/RapidAI/RapidLaTeXOCR/releases/tag/v0.0.0
Model origin: https://github.com/lukas-blecher/LaTeX-OCR

The three ONNX graphs and tokenizer are shipped unmodified. Their exact byte
lengths and SHA-256 checksums are recorded in config.json. The Kotlin image
preprocessor, model runner, cache and Android integration are implemented here.
Keep both accompanying MIT license notices when distributing the weights.

Contract: grayscale float32 NCHW [1,1,H,W], 32-pixel padding, maximum 672x192,
normalization (pixel/255 - 0.7931)/0.1738. The learned resizer runs before the
encoder. The decoder accepts int64 tokens, bool mask, float32 encoder context,
starts at BOS=1 and stops at EOS=2, with greedy decoding and a 512-token limit.

Intended for a tightly cropped printed formula. Whole-page layout analysis and
handwritten formula accuracy are not covered by this integration.

Android regression fixture: tests/test_files/6.png from the RapidLaTeXOCR repo
(app/src/androidTest/assets/formula-hyperbola.png); expected formula:
{\frac{x^{2}}{a^{2}}}-{\frac{y^{2}}{b^{2}}}=1.
