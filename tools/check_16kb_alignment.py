#!/usr/bin/env python3
"""APK の中の 64 ビット用のネイティブ（.so）が、16 KB ページに対応しているかを確かめる。

Google Play は、Android 15 以降を対象にするアプリに 16 KB ページへの対応を求める。
.so の LOAD（メモリに読み込む区切り）の境界がすべて 16 KB 以上なら対応している。
16 KB ページの端末は 64 ビットだけなので、arm64-v8a と x86_64 を見る。

物理エンジンの .so は、Maven の版（4 KB）の代わりに、作り直したもの（tools/build_boks2d_android.sh）が入るはず。
入れ替わらなかったときや、あとで 16 KB に対応していないライブラリを足したときに、ここで止める。

使い方：python3 tools/check_16kb_alignment.py app/build/outputs/apk/debug/app-debug.apk
対応していない .so があるか、物理エンジンの .so（libboks2d.so）が 64 ビットのどちらかに無ければ、名前を出して 1 で終わる。
"""
import struct
import sys
import zipfile

PAGE = 16 * 1024
ABIS = ("arm64-v8a", "x86_64")
PT_LOAD = 1
# 必ず入っているはずの物理エンジンの .so
REQUIRED = "libboks2d.so"


def load_alignments(elf: bytes) -> list[int]:
    """64 ビット・リトルエンディアンの ELF の、LOAD の境界の一覧 [バイト]"""
    if elf[:4] != b"\x7fELF" or elf[4] != 2 or elf[5] != 1:
        raise ValueError("64 ビット・リトルエンディアンの ELF ではない")
    # ELF の頭：プログラムヘッダーの位置（0x20）、1 つの大きさと数（0x36・0x38）
    (phoff,) = struct.unpack_from("<Q", elf, 0x20)
    phentsize, phnum = struct.unpack_from("<HH", elf, 0x36)
    aligns = []
    for i in range(phnum):
        header = phoff + i * phentsize
        (p_type,) = struct.unpack_from("<I", elf, header)
        if p_type == PT_LOAD:
            (p_align,) = struct.unpack_from("<Q", elf, header + 0x30)
            aligns.append(p_align)
    return aligns


def main(apk: str) -> int:
    checked, bad = 0, []
    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        for name in names:
            parts = name.split("/")  # lib/<ABI>/<名前>.so
            if len(parts) == 3 and parts[0] == "lib" and parts[1] in ABIS and name.endswith(".so"):
                checked += 1
                smallest = min(load_alignments(z.read(name)))
                if smallest < PAGE:
                    bad.append(f"{name}（境界 {smallest} バイト）")
    # 物理エンジンの .so が 64 ビットの両方に入っていること（入っていないと、上の確かめは 0 個でも通ってしまう）
    missing = [f"lib/{abi}/{REQUIRED}" for abi in ABIS if f"lib/{abi}/{REQUIRED}" not in names]
    if missing:
        print("物理エンジンの .so が APK に無い：")
        for m in missing:
            print("  " + m)
        return 1
    if bad:
        print("16 KB ページに対応していない .so がある：")
        for b in bad:
            print("  " + b)
        return 1
    print(f"64 ビット用の .so {checked} 個は、すべて 16 KB ページに対応している")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
