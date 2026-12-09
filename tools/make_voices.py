"""Record every line in app/build/voices/inventory.tsv with Piper neural voices (offline, no account).

    1. ./gradlew testDebugUnitTest --tests com.frenchprep.app.VoiceInventoryTest   (writes the inventory)
    2. pip install piper-tts lameenc ; download fr_FR-siwis-medium and fr_FR-upmc-medium from
       https://huggingface.co/rhasspy/piper-voices into MODELS
    3. python tools/make_voices.py app/build/voices/inventory.tsv MODELS OUT_DIR   (skips files already made)
    4. zip OUT_DIR/*.mp3 into voices-vN.zip and upload it to the GitHub release "voices-vN" (pre-release)

Voices: siwis (CC-BY 4.0) for narration and speaker A, upmc Pierre / Jessica (CC-BY-SA 4.0) for B and C.
"""
import os, sys, time
import lameenc
from piper import PiperVoice
from piper.config import SynthesisConfig

inv, models, out = sys.argv[1:4]
os.makedirs(out, exist_ok=True)
siwis = PiperVoice.load(os.path.join(models, "fr_FR-siwis-medium.onnx"))
upmc = PiperVoice.load(os.path.join(models, "fr_FR-upmc-medium.onnx"))
VOICE = {"-": (siwis, None), "A": (siwis, None), "B": (upmc, 1), "C": (upmc, 0)}

def mp3(pcm: bytes, rate: int) -> bytes:
    e = lameenc.Encoder()
    e.set_bit_rate(40); e.set_in_sample_rate(rate); e.set_channels(1); e.set_quality(2)
    return e.encode(pcm) + e.flush()

rows = [l.rstrip("\n").split("\t") for l in open(inv, encoding="utf8") if l.strip()]
t0 = time.time(); done = 0
for i, (key, spk, text) in enumerate(rows):
    path = os.path.join(out, key + ".mp3")
    if os.path.exists(path): continue
    voice, sid = VOICE.get(spk, VOICE["-"])
    chunks = list(voice.synthesize(text, syn_config=SynthesisConfig(speaker_id=sid, length_scale=1.05)))
    pcm = b"".join(c.audio_int16_bytes for c in chunks)
    tmp = path + ".part"
    with open(tmp, "wb") as f: f.write(mp3(pcm, chunks[0].sample_rate))
    os.replace(tmp, path); done += 1
    if done % 200 == 0: print(f"{i + 1}/{len(rows)} in {time.time() - t0:.0f}s", flush=True)
print(f"done: {done} new files in {time.time() - t0:.0f}s", flush=True)
