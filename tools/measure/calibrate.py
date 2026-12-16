#!/usr/bin/env python3
"""악기 메뉴의 음원마다 크기(dB)를 맥 기준값에 맞춰 core/.../Gains.kt에 쓴다.

맥에서 안드로이드 소리 엔진(engine.c)을 FluidSynth 맥판(같은 2.6.3)·sfizz로 오프라인 렌더해 잰다(소리 안 남).
기준: 맥 앱 기본값, 「주님의 선하심」 풀 반주·멜로디 켬·카운트인 끔, 앞 12초, 0.5초 최대값 평균(맥 band 측정, 11/28)
사용: tools/measure/calibrate.py <측정도구> <사건파일> <음원폴더> <GeneralUser.sf2>
"""
import math, os, re, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOUNDS = os.path.join(ROOT, "core/src/main/kotlin/app/kampala/accomp/core/Sounds.kt")
GAINS = os.path.join(ROOT, "core/src/main/kotlin/app/kampala/accomp/core/Gains.kt")
TARGET = {"piano": 0.31, "bass": 0.35, "pad": 0.09, "melody": 0.23, "drums": 0.29}
CH = {"piano": 0, "bass": 1, "pad": 2, "melody": 3, "drums": 4}
MENU = {"piano": "pianos", "pad": "pads", "melody": "leads", "bass": "basses", "drums": "drumKits"}
GAIN_NAME = {"piano": "piano", "pad": "pad", "melody": "lead", "bass": "bass", "drums": "drums"}
DEFAULT = {"melody": 2, "piano": 5, "bass": 0, "pad": 2, "drums": 0}  # Sounds.defaults와 같은 위치

measure, events, folder, builtin = sys.argv[1:5]
text = open(SOUNDS, encoding="utf-8").read()


def menu(name):
    body = re.search(r"val %s = listOf\((.*?)\n    \)" % name, text, re.S).group(1)
    out = []
    for m in re.finditer(r'SoundChoice\("([^"]+)", (null|"[^"]+"|TOH|MS), (\d+), Gains\.\w+\[\d+\](, percussion = true)?\)', body):
        f = m.group(2)
        f = None if f == "null" else {"TOH": "TimbresOfHeaven.sf2", "MS": "MuseScore_General.sf2"}.get(f, f.strip('"'))
        out.append((m.group(1), f, int(m.group(3)), bool(m.group(4))))
    return out


menus = {p: menu(MENU[p]) for p in CH}
gains = {p: [0.0] * len(menus[p]) for p in CH}


def run(choice, gain_of):
    cfg = os.path.join(os.path.dirname(events), "cal.cfg")
    with open(cfg, "w") as w:
        w.write(f"click {builtin}\n")
        for p, ch in CH.items():
            name, f, prog, perc = choice[p]
            w.write(f"{ch} {os.path.join(folder, f) if f else builtin} {prog} {int(perc)} {gain_of(p)}\n")
    line = subprocess.run([measure, cfg, events, "12.5"], capture_output=True, text=True).stdout
    vals = dict(re.findall(r"(piano|bass|pad|melody|drums) ([0-9.]+)", line))
    return {k: float(v) for k, v in vals.items()}, line.strip()


defaults = {p: menus[p][DEFAULT[p]] for p in CH}
for p in CH:
    for i, c in enumerate(menus[p]):
        choice = dict(defaults); choice[p] = c
        level, _ = run(choice, lambda q: 0)
        gains[p][i] = round(20 * math.log10(TARGET[p] / level[p]), 1) if level[p] > 0 else 0.0
        print(f"{p:6} {c[0]:24} 0dB에서 {level[p]:.3f} → {gains[p][i]:+.1f} dB")

# 확인: 맞춘 값으로 다시 재서 기준과 차이
worst = 0
for p in CH:
    for i, c in enumerate(menus[p]):
        choice = dict(defaults); choice[p] = c
        idx = {q: (i if q == p else DEFAULT[q]) for q in CH}
        level, line = run(choice, lambda q: gains[q][idx[q]])
        worst = max(worst, abs(20 * math.log10(level[p] / TARGET[p])))
level, line = run(defaults, lambda q: gains[q][DEFAULT[q]])
print("기본값 확인:", line)
print(f"맞춘 뒤 기준과 가장 큰 차이 {worst:.2f} dB")

with open(GAINS, "w", encoding="utf-8") as w:
    w.write("package app.kampala.accomp.core\n\n")
    w.write("// 악기 메뉴별 크기(dB). tools/measure/calibrate.py가 맥에서 FluidSynth로 재서 쓴 값(손으로 고치지 말 것). 순서는 Sounds의 각 목록\n")
    w.write("internal object Gains {\n")
    for p in ["piano", "pad", "melody", "bass", "drums"]:
        g = gains[p] + ([0.0] if MENU[p] in ("pads", "basses", "drumKits") else [])  # "없음" 자리
        w.write(f"    val {GAIN_NAME[p]} = floatArrayOf({', '.join(f'{x}f' for x in g)})\n")
    w.write("}\n")
print("썼음:", GAINS)
