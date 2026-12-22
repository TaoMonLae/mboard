"""Rebuild prefix lists with an optional cache directory, or audit local assets with --check."""
from collections import Counter
from hashlib import sha256
from pathlib import Path
import re
from statistics import median
import sys
import tempfile
import unicodedata
from urllib.request import urlopen

from word_frequencies import frequencies, ranked

ROOT = Path(__file__).resolve().parents[1]
SOURCES = {
    "shn": ("NoerNova/ShanNLP",
            "a9aa288863fcc7482ae63a6d5928f8d218f35bf3",
            "LICENSE.txt",
            "shannlp/corpus/words_shn.txt"),
    "mnw": ("Barnista/MonDictDB",
            "a112735f8800694a6adc8d14c4d9d3f4a4833caf",
            "LICENSE",
            "docs/assets/database/word_1.js",
            "docs/assets/database/word_2.js",
            "docs/assets/database/word_3.js"),
    "ksw": ("dangerchitthu/myanmar-karen-word-lists",
            "7f8dae1889c874f08a547f19ad4a84b95b043935",
            "LICENSE.txt",
            "sgaw-word-list.txt"),
}
HASHES = {
    "keyboards-LICENSE.md": "5d4e89ab6adf2f4f25c749660ea4e9b2af22f569c1a8c9ef6ad275796721662b",
    "lexical-models-LICENSE.md": "ad407ab113db44681d4f8e7d1f0562c3f4ef7fa3a7e86b4108b6bf7aff5e24c7",
    "lexical-models-wordlist.tsv": "a5b6a5eb719e652b23cff82200143770011087d3fefba843a46ac53ecf72f18b",
    "MonDictDB-word_1.js": "a05bdafeaf11c2ef81ee9516c812a5a3d64de4dd9a0b5f21a3c48a4fb16e869c",
    "MonDictDB-word_2.js": "f3b1221cfaae7fb3eb4760bf8195cb6cddf6631260c40a101a2fb43574483a2d",
    "MonDictDB-word_3.js": "83001311ee2506d0b5975ad42428b8fd6787fa98dd0e3b7ac3a1916490ad34c7",
    "ShanNLP-words_shn.txt": "c9788f2b3ffe51037f85e4df79c54aca3abae6cd4ec94c4131c52da449733894",
    "myanmar-karen-word-lists-sgaw-word-list.txt": "318c5b3345e9fe350d7e5c55b877575ac497a020ec5751be0342389388fef4d5",
    "MonDictDB-LICENSE": "6fc4b938d5ec899c75a106a8ceb76b265d7e2c4e82af2137dacdaf3daf7f8b5b",
    "ShanNLP-LICENSE.txt": "c71d239df91726fc519c6eb72d318ec65820627232b2f796219e87dcf35d0ab4",
    "myanmar-karen-word-lists-LICENSE.txt": "c033a33f7280f7f7e42bc0d81a64a2a63ae5b778b0ae8c18507a80cf7ee3c4de",
}
# MBoard priorities outside the upstream headwords. Require explicit review for any new gaps.
ADDITIONS = {"mnw": {"ရာမည", "မအရေဝ်"}, "ksw": {"ဂီၤလၢအဂ့ၤ", "အဂ့ၤ", "အခဲအံၤ"}}
# Quarantine exact doubled marks. Never deduplicate marks globally across languages.
EXCLUSIONS = {"shn": {"သႅင််ရိုင်း", "သႅင််မတ်းမီႈ", "ၶိုၼ်းးသိမ်းဢဝ်"}}

PRIORITY = {
    "shn": "မႂ်ႇသုင် ၶွပ်ႈၸႂ် မိူင်း တႆး လိၵ်ႈ ၵႂႃႇ ၵူၼ်း မႂ်ႇ သုင် ၶႃႈ ၵိၼ် ၶဝ်ႈ ၼႆႉ ဝၼ်း ႁဝ်း သူ ၸႂ် ႁၵ်ႉ ၵၢၼ် ၸိုဝ်ႈ ၸၢႆး ၼၢင်း ယဝ်ႉ မီး တီႈ ပဵၼ် လႄႈ ႁႂ်ႈ ၼႂ်း ဢၼ် ၶဝ် တႃႇ ပီႈ ၼွင်ႉ သႃႇ ႁိူၼ်း မႃး လႆႈ ၵူႈ ႁူႉ ၵႂၢမ်း ႁဵတ်း",
    "mnw": "မၚ်္ဂလ မန် ဂကူ တ္ၚဲ ဒုၚ် ဘာသာ ဂလာန် ဗွဲ မိက် လိက် ကျာ် အရေဝ် တၠ ခိုဟ် စိုတ် ရာမည ဍုၚ် တၚ်ဂုဏ် ကောန် ပ္ဍဲ ဂွံ ဍာ် ဂှ် ပရေၚ် ညး မွဲ ကဵု ဟွံ အာ ဒှ် မိ မအရေဝ် မၞိဟ် သ္ၚိ မု နကဵု စိုပ် ပိုဲ နွံ ဗှ် သွက်",
    "ksw": "ဂီၤလၢအဂ့ၤ တၢ်ဘျုး တၢ် ကညီ မုၢ်နံၤ ဂ့ၤ ဟဲ လၢ အိၣ် ပှၤ ကစၢ် ယွၤ ဆၢ ကလုာ် ကျိာ် သး အဲၣ် အဂ့ၤ နံၤ မုၢ် ဘၣ် ဒီး တဖၣ် အံၤ အဝဲ တၢ်အဲၣ် ပျဲ မ့ၢ် အိၣ်ဆူၣ် ကွၢ် ကလုၢ် ဖိ ထံ ဟံၣ် အကျိၤ အခဲအံၤ တုၤ လဲၤ သ့ၣ်ညါ ထီဘိ ဒိၣ် နီၢ်",
}
# Only offer words reachable on the respective layouts.
LETTERS = {
    "shn": "ငတထပမယရလဝသဢိုီူေဵံ့း်ျြွၢၵၶၷၸၹၺၻၼၽၾၿႀႁႂႃႄႅႆႇႈႉႊ",
    "mnw": "ကခဂဃငစဆဇဈဉညဋဌဍဎဏတထဒဓနပဖဗဘမယရလဝသဟဠအဣဤဥဦဧဨဩဪါာိီုူေဲဳဴဵံ့း္်ျြွှဿၚၛၜၝၞၟၠ",
    "ksw": "ကခဂဃငစဆညတထဒနပဖဘမယရလဝသဟအဧါာိီုူဲံ့း်ျြွှၠၡၢၣၤ",
}


def read(cache, repo, rev, path):
    name = repo.split("/")[-1] + "-" + Path(path).name
    target = cache / name
    if not target.exists():
        with urlopen(f"https://raw.githubusercontent.com/{repo}/{rev}/{path}", timeout=45) as response:
            target.write_bytes(response.read())
    data = target.read_bytes()
    if sha256(data).hexdigest() != HASHES[name]:
        raise ValueError(f"Unexpected contents of {name}")
    return data.decode("utf-8-sig")


def extract(tag, chunks):
    if tag == "mnw":
        # Read just the headword column. Never execute the source JavaScript or SQL.
        for chunk in chunks:
            for line in chunk.splitlines():
                row = re.match(r"^\(\d+,\s*(?:NULL|\d+),\s*'([^']+)',", line)
                if row and "'mnw'," in line:
                    yield re.sub("—[၀-၉]+$", "", row[1])
    else:
        yield from chunks[0].splitlines()


def valid(tag, word):
    return (2 <= len(word) <= 40 and all(c in LETTERS[tag] for c in word)
            and ("က" <= word[0] <= "ဪ" or word[0] in "ၚၛၜၝဿၡၵၶၷၸၹၺၻၼၽၾၿႀႁ")
            and not word.endswith("္") and unicodedata.normalize("NFC", word) == word
            and not (tag == "shn" and ("််" in word or "းး" in word)))


def check_priorities(tag, words):
    priorities = PRIORITY[tag].split()
    missing = set(priorities) - set(words)
    if missing or len(priorities) != len(set(priorities)):
        raise ValueError(f"Missing or duplicate {tag} priorities: {sorted(missing)}")
    return priorities


def add_anonta(cache, words, notices):
    model = "keymanapp/lexical-models"
    version = "c848c9990180ad5bea270889e37bf5873fb52fd3"
    folder = "release/ait/ait.mnw.mon"
    for repo, rev, path, purpose in [
        ("keymanapp/keyboards", "7225701d383cf8317f595bfd73481fcd87524f44",
         "release/m/mon_anonta", "Mon Anonta keyboard layout and typing rules adapted by MBoard."),
        (model, version, folder, "Mon word list filtered and ranked by MBoard."),
    ]:
        license_text = read(cache, repo, rev, path + "/LICENSE.md")
        notices.append(f"{purpose}\nhttps://github.com/{repo}/tree/{rev}/{path}\n\n{license_text.strip()}")
    source = read(cache, model, version, folder + "/source/wordlist.tsv")
    entries = {line.partition("\t")[0] for line in source.splitlines() if line and not line.startswith("#")}
    candidates = {w for w in entries - words if valid("mnw", w)}
    # Count against the full candidate set first so fragments don't outrank longer matches.
    evidence = frequencies("mnw", words | candidates, cache)
    words.update(w for w in candidates if evidence[w] >= 2)


def build(cache):
    cache.mkdir(parents=True, exist_ok=True)
    outputs = ROOT / "Core/Resources", ROOT / "android/app/src/main/assets"
    notices = []
    for tag, (repo, rev, license_path, *paths) in SOURCES.items():
        license_text = read(cache, repo, rev, license_path)
        notices.append(f"{repo} · https://github.com/{repo}/tree/{rev}\n"
                       f"Filtered, deduplicated and reordered by MBoard.\n\n{license_text.strip()}")
        source = set(extract(tag, [read(cache, repo, rev, p) for p in paths]))
        excluded = EXCLUSIONS.get(tag, set())
        if not excluded <= source:
            raise ValueError(f"Recheck {tag} exclusions")
        words = {w for w in source - excluded if valid(tag, w)}
        for word in ADDITIONS.get(tag, set()):
            if not valid(tag, word) or word in source:
                raise ValueError(f"Recheck {tag} addition: {word}")
            words.add(word)
        if tag == "mnw":
            add_anonta(cache, words, notices)
        priorities = check_priorities(tag, words)
        counts = frequencies(tag, words, cache)
        # A headword that starts many compounds is a useful short completion.
        starts = Counter(w[:i] for w in words for i in range(2, len(w)) if w[:i] in words)
        ordered = ranked(words, priorities, counts, starts)
        print(tag, len(words), *ordered[:6])
        for folder in (outputs[0], outputs[1] / "language"):
            (folder / f"{tag}.txt").write_text("\n".join(ordered) + "\n", encoding="utf-8")
    notices.append("""Ranking uses aggregate word counts, with MBoard priority additions.
Shan Wikipedia contributors via NoerNova/ShanNLP (shnwiki_freq.txt)
https://shn.wikipedia.org/
Mon Wikipedia contributors via MonDevHub/MonCorpusCollection (wikipedia_shard_001)
https://github.com/MonDevHub/MonCorpusCollection/blob/830b1b37710ccda8c6f4864118d9afb535bffc17/provenance/wikipedia_urls.txt
S’gaw Karen contributors to Wikimedia Incubator
https://incubator.wikimedia.org/wiki/Special:PrefixIndex/Wp/ksw/
Wikimedia text under CC BY-SA 4.0 https://creativecommons.org/licenses/by-sa/4.0/
No article text is bundled. MBoard filters and reorders existing headwords.""")
    for folder in (outputs[0], outputs[1] / "licenses"):
        (folder / "RegionalWords-LICENSE.txt").write_text("\n\n".join(notices) + "\n", encoding="utf-8")


def check():
    """Report idealized top-three reach for isolated entries, without learning."""
    ios, android = ROOT / "Core/Resources", ROOT / "android/app/src/main/assets"
    for name in [f"{tag}.txt" for tag in SOURCES] + ["RegionalWords-LICENSE.txt"]:
        data = (ios / name).read_bytes()
        folder = "licenses" if name.endswith("-LICENSE.txt") else "language"
        if data != (android / folder / name).read_bytes():
            raise ValueError(f"Platform copies differ for {name}")
        if folder == "licenses":
            continue
        words = data.decode("utf-8").splitlines()
        if not words or len(set(words)) != len(words):
            raise ValueError(f"Empty or duplicate entries in {name}")
        check_priorities(name[:-4], words)
        counts = Counter()
        saved = []
        for word in words:
            if not valid(name[:-4], word):
                raise ValueError(f"Invalid entry in {name}: {word}")
            first = len(word)
            for length in range(1, len(word)):
                prefix = word[:length]
                if counts[prefix] < 3:
                    first = min(first, length)
                    counts[prefix] += 1
            saved.append(max(0, len(word) - first - 1))
        print(name, len(words), "entries,", sum(n > 0 for n in saved),
              "with a shorter top-three path, median net scalar savings", median(saved))


if __name__ == "__main__":
    if sys.argv[1:] == ["--check"]:
        check()
    else:
        with tempfile.TemporaryDirectory() as temp:
            build(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(temp))
