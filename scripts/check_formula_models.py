"""Verify bundled model hashes, ONNX contracts and an upstream formula fixture.

Run with a Python-compatible onnxruntime (>=1.19.2), numpy and Pillow installed.
This checks weights independently; use FormulaSmokeInstrumentation for Android code.
"""
import hashlib
import json
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
MODELS = ROOT / "app/src/main/assets/models/latex"
CONFIG = json.loads((MODELS / "config.json").read_text())


def pad(image):
    pixels = np.asarray(image.convert("L"), dtype=np.float32)
    low, high = float(pixels.min()), float(pixels.max())
    if high - low < 8:
        raise ValueError("blank image")
    pixels = (pixels - low) * 255 / (high - low)
    if pixels.mean() < 128:
        pixels = 255 - pixels
    y, x = np.where(pixels < 128)
    crop = pixels[y.min(): y.max() + 1, x.min(): x.max() + 1]
    h, w = crop.shape
    output = np.full(((h + 31) // 32 * 32, (w + 31) // 32 * 32), 255, dtype=np.uint8)
    output[:h, :w] = crop.astype(np.uint8)
    return Image.fromarray(output)


def fit(image):
    w, h = image.size
    ratio = min(1.0, CONFIG["maxWidth"] / w, CONFIG["maxHeight"] / h)
    if ratio < 1:
        image = image.resize((max(1, int(w * ratio)), max(1, int(h * ratio))), Image.Resampling.BILINEAR)
    w, h = image.size
    if min(w, h) < 32:
        output = Image.new("L", (max(32, w), max(32, h)), 255)
        output.paste(image, (0, 0))
        image = output
    return image


def tensor(image):
    data = np.asarray(image, dtype=np.float32)
    return ((data / 255 - CONFIG["mean"]) / CONFIG["std"])[None, None]


def session(name):
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    return ort.InferenceSession(str(MODELS / name), options, providers=["CPUExecutionProvider"])


def main():
    for name, record in CONFIG["files"].items():
        path = MODELS / name
        assert path.stat().st_size == record["bytes"], name
        with path.open("rb") as stream:
            assert hashlib.file_digest(stream, "sha256").hexdigest() == record["sha256"], name
    print("PASS: all bundled model sizes and SHA-256 hashes")

    fixture = ROOT / "app/src/androidTest/assets/formula-hyperbola.png"
    initial = fit(pad(Image.open(fixture)))
    width, height = initial.size
    ratio = 1.0
    resizer = session("image_resizer.onnx")
    for _ in range(10):
        height = max(1, int(height * ratio))
        prepared = pad(fit(initial.resize((width, height), Image.Resampling.BILINEAR)))
        values = resizer.run(None, {resizer.get_inputs()[0].name: tensor(prepared)})[0]
        width = (int(np.argmax(values)) + 1) * 32
        if width == prepared.width:
            break
        ratio = width / prepared.width
    del resizer
    encoder = session("encoder.onnx")
    encoded = encoder.run(None, {encoder.get_inputs()[0].name: tensor(prepared)})[0]
    del encoder
    decoder = session("decoder.onnx")
    inputs = {value.type: value.name for value in decoder.get_inputs()}
    assert set(inputs) == {"tensor(int64)", "tensor(bool)", "tensor(float)"}, inputs
    print("PASS: encoder input [1,1,H,W], decoder int64 tokens / bool mask / float context")
    vocab = json.loads((MODELS / "tokenizer.json").read_text())["model"]["vocab"]
    reverse = {value: key for key, value in vocab.items()}
    tokens = [CONFIG["bosToken"]]
    output = []
    for _ in range(CONFIG["maxTokens"]):
        ids = np.asarray([tokens], dtype=np.int64)
        logits = decoder.run(None, {
            inputs["tensor(int64)"]: ids,
            inputs["tensor(bool)"]: np.ones_like(ids, dtype=bool),
            inputs["tensor(float)"]: encoded,
        })[0]
        assert logits.shape[-1] > max(reverse), (logits.shape, len(vocab))
        next_token = int(np.argmax(logits[0, -1]))
        if next_token == CONFIG["eosToken"]:
            break
        output.append(reverse[next_token])
        tokens.append(next_token)
    else:
        raise AssertionError("EOS not reached")
    latex = "".join(output).replace("Ġ", " ").replace("Ċ", "\n").replace("č", "\r").strip()
    compact = "".join(ch for ch in latex if not ch.isspace() and ch not in "{}")
    assert compact == r"\fracx^2a^2-\fracy^2b^2=1", latex
    print("PASS: real formula:", latex)


if __name__ == "__main__":
    main()
