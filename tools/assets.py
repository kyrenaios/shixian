"""Rebuilds what the app takes from elsewhere: trimmed fonts, the default catalogue and the narrow seal.

Usage: python3 tools/assets.py [catalogue] [seal] [fonts] [coverage]   (fonts take half a minute; needs fontTools; run from the project folder)

The fonts need fonts/OFLKangxi-Regular.otf v0.100 (github.com/fangquinlan/kangxi-1716, checksum beside it) and GenRyuMin TW SemiBold installed.
"""
import pathlib
import re
import subprocess
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
MAIN = ROOT / 'app/src/main'
ICONS_AT = next((p for p in (ROOT.parent / 'guanxiang', ROOT.parent / 'shixian-icons') if p.exists()), None)  # a checkout of 觀象, for the catalogue
if ICONS_AT: sys.path.append(str(ICONS_AT))
# Apps that are never opened: in 存目 from the start
ASIDE = {'時憲書 (spare)', 'Nova Prime', 'SIM Toolkit', 'Linux Terminal', 'Sound Amplifier', 'Voice Access', 'Pixel diagnostics',
         'Live Transcribe', 'Sound Notifications', 'Gboard', 'Google services', 'Google Meet', 'Emergency alerts', 'System files',
         'Android Auto', 'Cross-device services', 'AICore'}

# Modern standard forms that the 1716 dictionary prints, and encodes, differently
OLD_FORMS = dict(pair for pair in '''敘敍 清淸 刪删 啟啓 青靑 戶户 為爲 內内 產産 眾衆 裡裏 床牀 峰峯 群羣 真眞 綠緑 強强 衛衞 溫温 線綫 污汚 隸隷 鉤鈎 顏顔
 彥彦 稅税 說説 脫脱 悅悦 銳鋭 閱閲 錄録 兌兑 教敎 黃黄 別别 冊册 匯滙 吳吴 巨巨 毀毁 沒没 查査 奐奂 換换 污汙 灶竈 鏽銹 麵麪 豔艶 鑒鑑 秘祕 拋抛 糧粮 裝裝
 著着 麼麽 臺臺 劍劒 舖鋪 鄉鄕 即卽 既旣 概槪 絕絶 歲歳 虛虚 頻頻 晚晩 免免 每毎 敏敏 海海 步歩 涉渉 姬姫 鎮鎭 慎愼 填塡 顛顚 值値 尚尙 吞呑 告吿 周周 調調 黑黒 墨墨 緒緖 諸諸 者者 都都 兩兩 搜捜 插揷 瓶甁 研硏 併倂 屏屛 聯聯 關關 總總 窗窻 污污'''.split())


def missing_of(font, text):
    cmap = font.getBestCmap()
    return [c for c in text if ord(c) not in cmap]


def trim(source, number, unicodes, out, aliases=()):
    options = subset.Options(layout_features=[], name_IDs=['*'], notdef_outline=True, hinting=False, desubroutinize=False, font_number=number)
    font = subset.load_font(str(source), options)
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=unicodes)
    subsetter.subset(font)
    for table in font['cmap'].tables:
        for modern, old in aliases:
            if table.isUnicode() and ord(modern) not in table.cmap and ord(old) in table.cmap:
                table.cmap[ord(modern)] = table.cmap[ord(old)]
    font.save(out)
    print(out.name, out.stat().st_size // 1024, 'KB')
    return font


def coverage():
    """Android reports a character as present if any system font has it, so the app needs to know what each font really holds."""
    for name in 'kangxi', 'ming', 'chongxi_seal':
        bits = bytearray(8192)
        for code in TTFont(MAIN / f'assets/{name}.otf', lazy=True).getBestCmap():
            if code < 0x10000:
                bits[code >> 3] |= 1 << (code & 7)
        (MAIN / f'assets/{name}.has').write_bytes(bits)
        print(name, sum(b.bit_count() for b in bits), 'characters')


def fonts():
    assets = MAIN / 'assets'
    kangxi = trim(ROOT / 'fonts/OFLKangxi-Regular.otf', 0, range(0x4E00, 0xA000), assets / 'kangxi.otf', OLD_FORMS.items())
    big5 = [bytes((hi, lo)).decode('big5', 'ignore') for hi in range(0xA4, 0xC7) for lo in [*range(0x40, 0x7F), *range(0xA1, 0xFF)]]
    common = ''.join(c for c in big5 if '\u4e00' <= c <= '\u9fff')
    gaps = missing_of(kangxi, common)
    gb = [bytes((hi, lo)).decode('gb2312', 'ignore') for hi in range(0xB0, 0xF8) for lo in range(0xA1, 0xFF)]
    simplified = missing_of(kangxi, [c for c in gb if c])
    print(f'{len(gaps)} of {len(common)} common characters not in the Kangxi font:', ''.join(gaps))
    path, index = subprocess.run(['fc-match', '-f', '%{file}\n%{index}', 'GenRyuMin TW:style=SB'], capture_output=True, text=True).stdout.split('\n')
    plain = [*range(0x20, 0x250), *range(0x1E00, 0x1F00), *range(0x2010, 0x2060), *range(0x3000, 0x3100), *map(ord, {*gaps, *simplified, '錶'})]
    trim(path, int(index) & 0xFFFF, plain, assets / 'ming.otf')


def catalogue():
    """One line per component prefix: prefix, category number from 0 (or - for 存目)."""
    from icons import CATEGORIES, ICONS
    number = {name: i for i, (name, _, _) in enumerate(CATEGORIES)}
    full = lambda p: p.replace('/.', '/' + p.split('/')[0] + '.')  # as Android writes components
    lines = [f"{full(prefix)}\t{'-' if icon[0] in ASIDE else number[icon[2]]}" for icon in ICONS for prefix in icon[1].split('|') if prefix and not prefix.startswith('PENDING')]
    (MAIN / 'assets/catalogue.txt').write_text('\n'.join(lines) + '\n')
    print('catalogue:', len(lines), 'prefixes,', sum(x.endswith('-') for x in lines), 'in 存目')


def seal():
    import strip
    svg = strip.svg()
    paths = re.findall(r' d="([^"]+)"', svg)
    body = '\n'.join(f'    <path android:fillColor="@color/{"carved" if i else "cinnabar"}" android:pathData="{d}" />' for i, d in enumerate(paths))
    (MAIN / 'res/drawable/seal_strip.xml').write_text(
        f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{strip.WIDTH / 10:g}dp" android:height="{strip.HEIGHT / 10:g}dp"\n'
        f'    android:viewportWidth="{strip.WIDTH}" android:viewportHeight="{strip.HEIGHT}">\n{body}\n</vector>\n')
    print('seal:', len(paths), 'paths, longest', max(map(len, paths)))


if __name__ == '__main__':
    for part in sys.argv[1:] or ('catalogue', 'seal', 'fonts', 'coverage'):
        globals()[part]()
