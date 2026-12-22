"""Build-time ranking only. Count existing headwords, never import corpus text as suggestions."""
from collections import Counter, defaultdict
from hashlib import sha256
import json
import re
from unicodedata import normalize
from urllib.request import Request, urlopen

# Permanent revision IDs of the Myanmar-script titles in the S'gaw Karen Incubator.
KAREN = (
    "6625988 5831654 7022200 7022226 6233795 5572381 5657855 6980853 7041989 "
    "7041951 6767725 6187566 5646307 5602167 7022209 5657856 5572384 5572385 "
    "5572386 5635440 6506110 5831660 7022338 7013010 5572387 5657858 5637278 "
    "6332460 5572388 5572389 5957176 5606966 6026744 5293840 6976397 5261398 "
    "6976395 5399932 4192514 5611170 5626319 5620462 5637218 6306480 5246347"
)
SOURCES = {
    "my": ("my.tsv", "https://www.openslr.org/resources/80/line_index_female.tsv",
           "57f077f2e43ad8f38092a14c5582f7a840629d956cf85cd60829fd211bd34d43"),
    "shn": ("ShanNLP-shnwiki_freq.txt", "https://raw.githubusercontent.com/NoerNova/ShanNLP/"
            "a9aa288863fcc7482ae63a6d5928f8d218f35bf3/shannlp/corpus/shnwiki_freq.txt",
            "203cf44e006f6322059b68404f2b2b4347b2a24a8202ced1ae2bb06cebc497b5"),
    "mnw": ("mnw.txt", "https://raw.githubusercontent.com/MonDevHub/MonCorpusCollection/"
            "830b1b37710ccda8c6f4864118d9afb535bffc17/shards/wikipedia_shard_001.txt",
            "d742db66d6e7f4e1b294e5335470db30c5d4403027d6ea16a84d472bd8864c32"),
    "ksw": ("ksw-text.json", "https://incubator.wikimedia.org/w/api.php?action=query&prop=revisions"
            "&rvslots=main&rvprop=content%7Cids&format=json&formatversion=2&revids=" + KAREN.replace(" ", "%7C"),
            "254d58ef95b7bd2f225a9a15f2436219282272898b0179d16db5ee18e694124f"),
}


def source(tag, cache):
    name, url, digest = SOURCES[tag]
    path = cache / name
    if not path.exists():
        request = Request(url, headers={"User-Agent": "MBoard-dictionary/1.0 (https://github.com/eimg/mboard)"})
        with urlopen(request, timeout=90) as response:
            path.write_bytes(response.read())
    data = path.read_bytes()
    if tag == "ksw":
        # Page order and API metadata can change independently of revision text.
        pages = json.loads(data)["query"]["pages"]
        data = "\n".join(sorted(p["revisions"][0]["slots"]["main"]["content"] for p in pages)).encode()
    if sha256(data).hexdigest() != digest:
        raise ValueError(f"Unexpected frequency input: {name}")
    return data.decode("utf-8-sig")


def frequencies(tag, words, cache):
    text = source(tag, cache)
    if tag == "shn":
        return Counter({w: int(n) for w, n in re.findall(r"word=(.+?), f=(\d+)", text) if w in words})
    # Longest match within each run. Skip unknown scalars, never start inside a stack.
    trie = {}
    for word in words:
        node = trie
        for ch in word:
            node = node.setdefault(ch, {})
        node[None] = word
    counts = Counter()
    for token in re.finditer(r"[က-ဿၚ-ႏ]+", normalize("NFC", text)):
        run = token.group()
        i = 0
        while i < len(run):
            j, node, match = i, trie, None
            while j < len(run) and run[j] in node:
                node = node[run[j]]
                j += 1
                if None in node:
                    match = node[None]
            if match and (not i or run[i - 1] != "္"):
                counts[match] += 1
                i += len(match)
            else:
                i += 1
    return counts


def ranked(words, priorities, counts, starts):
    """Keep a curated lead per initial, then make room for frequent alternatives."""
    preferred = defaultdict(list)
    for word in priorities:
        preferred[word[0]].append(word)
    # Require repeated evidence. Keep the headword heuristic for ties and unseen words.
    order = sorted(words, key=lambda w: (-max(counts[w], 1), -starts[w], len(w), w))
    frequent = defaultdict(list)
    for word in order:
        if counts[word] >= 2:
            frequent[word[0]].append(word)
    lead = []
    for initial, choices in preferred.items():
        # Avoid three variants of one stem crowding out unrelated options.
        bucket = []
        for word in choices[:1] + frequent[initial][:3] + choices[1:]:
            if len(bucket) == 3:
                break
            if not any(word.startswith(other) for other in bucket):
                bucket.append(word)
        lead.extend(bucket)
    # A narrow prefix should still find all variants. At broader prefixes,
    # show other curated stems before derivatives of an earlier headword.
    stems, variants = [], []
    for word in priorities:
        if any(word.startswith(stem) for stem in stems):
            variants.append(word)
        else:
            stems.append(word)
    return list(dict.fromkeys(lead + stems + variants + order))
