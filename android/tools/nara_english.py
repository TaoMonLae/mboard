"""Convert only CMUdict's pronunciation data to Nara symbols at build time."""
import hashlib
import json
import re
import urllib.request
import zipfile

URL = 'https://files.pythonhosted.org/packages/27/5d/b14b1d8319c977771e8e94eb7f34404dd116f1d7d78dd9e0f2da87ac4609/cmudict-1.1.1-py3-none-any.whl'
DIGEST = '4b4737c0fa52375b1601d7b63824f155879a824064b6ecac07d347eae60fc046'
IPA = dict(zip(
    'AA AE AH AO AW AY B CH D DH EH ER EY F G HH IH IY JH K L M N NG OW OY P R S SH T TH UH UW V W Y Z ZH'.split(),
    'ɑː æ ʌ ɔː W I b ʧ d ð ɛ ɜːɹ A f ɡ h ɪ iː ʤ k l m n ŋ O Y p ɹ s ʃ t θ ʊ uː v w j z ʒ'.split(), strict=True))
REDUCED = {'AH0': 'ə', 'ER0': 'ɚ', 'IY0': 'i', 'UW0': 'u'}


def convert(path, dest):
    if not path.exists():
        urllib.request.urlretrieve(URL, path)
    if hashlib.sha256(path.read_bytes()).hexdigest() != DIGEST:
        raise ValueError('Unexpected CMUdict archive')
    with zipfile.ZipFile(path) as data:
        notice = data.read('cmudict/data/LICENSE').decode()
        lines = data.read('cmudict/data/cmudict.dict').decode().splitlines()
    words = {}
    for line in lines:
        word, *phones = line.partition('#')[0].split()
        if not re.fullmatch("[a-z]+(?:'[a-z]+)*", word):
            continue
        sounds = []
        for phone in phones:
            stress = {'1': 'ˈ', '2': 'ˌ'}.get(phone[-1], '')
            sounds.append(stress + REDUCED.get(phone, IPA[phone.rstrip('012')]))
        words[word] = ''.join(sounds)
    words.update({'read': 'ɹˈiːd', 'mboard': 'ˈɛm bˈɔːɹd', 'iphone': 'ˈI fˈOn', 'android': 'ˈændɹYd',
                  'meeting': 'mˈiːɾɪŋ', 'keyboard': 'kˈiːbɔːɹd', 'world': 'wˈɜːld',
                  'wifi': 'wˈIfˌI', 'myanmar': 'mjæn mˈɑːɹ', 'chatgpt': 'ʧˈæt ʤˈiː pˈiː tˈiː',
                  'app': 'ˈæp', 'apps': 'ˈæps', 'online': 'ˌɑːnlˈIn', 'facebook': 'fˈAsbʊk'})
    # One sorted string avoids constructing 120,000 dictionary entries at runtime.
    table = ''.join(f'{key}\t{words[key]}\n' for key in sorted(words))
    (dest / 'english.js').write_text('const englishTable = ' + json.dumps(table, ensure_ascii=False) + ';\n')
    print(f'English pronunciations: {len(words)}')
    return notice
