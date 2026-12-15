"""Stage the local Nara Lab export and the pinned single-threaded Web renderer."""
import argparse
import base64
import hashlib
import json
from pathlib import Path
import shutil
import sys
import tarfile
import urllib.request
import nara_english

android = Path(__file__).resolve().parents[1]
lab = android.parent / 'MacPlayground/.build'
parser = argparse.ArgumentParser()
parser.add_argument('--runtime', type=Path, default=lab / 'onnxruntime-web-1.24.2.tgz')
args = parser.parse_args()
voice = lab / 'packs/htet-myat-mixed'
assets = android / 'app/src/main/assets'
dest = assets / 'nara/pack'
dest.mkdir(exist_ok=True, parents=True)
if not args.runtime.exists():
    urllib.request.urlretrieve('https://registry.npmjs.org/onnxruntime-web/-/onnxruntime-web-1.24.2.tgz', args.runtime)
if base64.b64encode(hashlib.sha512(args.runtime.read_bytes()).digest()).decode() != (
        'L0vyau30A5reN/eBY/NsaJh0VTpu6Xc/c7y//S6wjU0p82CiaiYYktobDknZus8B6cQCMfufwgHCEHYxr2JQsA=='):
    sys.exit('Unexpected ONNX Runtime Web archive')
with tarfile.open(args.runtime) as package:
    for name in ('ort.wasm.min.js', 'ort-wasm-simd-threaded.mjs', 'ort-wasm-simd-threaded.wasm'):
        (dest / name).write_bytes(package.extractfile('package/dist/' + name).read())
for name in ('encoder.onnx', 'encoder.bin', 'decoder.onnx', 'decoder.bin', 'voice.json'):
    shutil.copyfile(voice / name, dest / name)
(assets / 'licenses/NaraMini.txt').write_text(
    (voice / 'NOTICE').read_text() + '\nMBoard modifications: Mixed INT4/INT8 compression, windowed inference and bilingual JavaScript frontend.\n\n'
    + (voice / 'LICENSE').read_text() + '\n\nEnglish pronunciations adapted from CMUdict\n\n'
    + nara_english.convert(lab / 'cmudict.whl', dest))

# Use the exact pronunciation data from the pinned Lab frontend.
sys.path.insert(0, str(lab / 'models/nara'))
from frontend import g2p_my as g, char_map, my_numbers
voicing, schwa = g.load_mined()
rules = {name: getattr(g, name) for name in
         ('INDEP_TO_A', 'ONSET', 'VELAR_PAL', 'ASPIRATE', 'V', 'VOICE_MAP', 'PUNCT')}
rules.update(final={c: g.final_class(c) for c in g.ONSET},
             closed={a + b: v for (a, b), v in g.RHYME_CLOSED.items()},
             lex=g.load_lexicon(), classifiers=sorted(g.CLASSIFIERS),
             voice=sorted(a + ':' + b for a, b in voicing), schwa=sorted(a + ':' + b for a, b in schwa),
             char=char_map.CHAR, rhyme=char_map.RHYME_SPLIT, digits=my_numbers.DIGITS,
             places=my_numbers.PLACES, creaky=my_numbers.CREAKY)
rules_json = json.dumps(rules, ensure_ascii=False)
(dest / 'rules.json').write_text(rules_json)

# The Android AAR can load single-file graphs straight from the APK.
import onnx
native = assets / 'nara-native'
native.mkdir(exist_ok=True)
(native / 'rules.js').write_text('const phonemize = burmeseFrontend(' + rules_json + ');')
for name in ('encoder', 'decoder'):
    graph = onnx.load(voice / (name + '.onnx'))
    onnx.save_model(graph, native / (name + '.nara'))
