package app.kampala.accomp.core

/**
 * 악기 메뉴 5개(Q30). 맥 Player.pianos·pads·leads·basses·drumKits와 같은 목록·순서.
 * 맥 내장 음원(gs_instruments.dls)은 안드로이드에 없어 그 자리는 앱에 든 GeneralUser로 바꿈(이름에 표시).
 * gain(dB)은 FluidSynth 기준으로 다시 잰 값: 「주님의 선하심」 풀 반주 앞 12초에서 악기 크기(0.5초 최대값 평균)가
 * 맥 기본값 측정(피아노 0.31 베이스 0.35 패드 0.09 멜로디 0.23 드럼 0.29)과 같아지게 맞춤. 측정: tools/measure
 */
data class SoundChoice(
    val name: String,
    /** 악기 라이브러리 폴더 안의 파일 이름(하위 폴더는 "폴더/파일"). null이면 앱에 든 GeneralUser */
    val file: String?,
    val program: Int,
    val gain: Float,
    val percussion: Boolean = false,
    /** "없음": 그 악기를 연주하지 않음 */
    val off: Boolean = false,
) {
    companion object {
        val NONE = SoundChoice("없음", null, 0, 0f, off = true)
        const val BUILT_IN = "GeneralUser-GS.sf2"
    }
}

object Sounds {
    private const val TOH = "TimbresOfHeaven.sf2"
    private const val MS = "MuseScore_General.sf2"

    val pianos = listOf(
        SoundChoice("기본 피아노 (GeneralUser)", null, 0, Gains.piano[0]),
        SoundChoice("업라이트 KW", "UprightPianoKW-20220221.sf2", 0, Gains.piano[1]),
        SoundChoice("업라이트 KW 밝은 소리", "UprightPianoKW-Bright.sf2", 0, Gains.piano[2]),
        SoundChoice("MuseScore 그랜드", MS, 0, Gains.piano[3]),
        SoundChoice("YDP 그랜드", "YDP-Grand.sf2", 0, Gains.piano[4]),
        SoundChoice("Salamander 그랜드 (sfz)", "AccurateSalamander-V6.3/sfz_live/Accurate-SalamanderGrandPiano_flat.Recommended.sfz", 0, Gains.piano[5]),
        SoundChoice("TOH 콘서트 그랜드", TOH, 0, Gains.piano[6]),
        SoundChoice("TOH 나일론 기타", TOH, 24, Gains.piano[7]),
        SoundChoice("TOH 스틸 기타", TOH, 25, Gains.piano[8]),
        SoundChoice("스패니시 클래식 기타", "SpanishClassicalGuitar.sf2", 0, Gains.piano[9]),
        SoundChoice("FSBS 일렉 기타 클린", "EGuitarFSBS-clean-small.sf2", 0, Gains.piano[10]),
        SoundChoice("FSBS 일렉 기타 재즈", "EGuitarFSBS-jazz-small.sf2", 0, Gains.piano[11]),
    )
    val pads = listOf(
        SoundChoice("웜 패드 (GeneralUser)", null, 89, Gains.pad[0]),
        SoundChoice("웜 패드 (MuseScore)", MS, 89, Gains.pad[1]),
        SoundChoice("느린 스트링 (MuseScore)", MS, 49, Gains.pad[2]),
        SoundChoice("뉴에이지 패드", "Pad-NewAge.sf2", 0, Gains.pad[3]),
        SoundChoice("콰이어 패드", "Pad-Choir.sf2", 0, Gains.pad[4]),
        SoundChoice("스윕 패드", "Pad-Sweep.sf2", 0, Gains.pad[5]),
        SoundChoice("보우드 패드", "Pad-Bowed.sf2", 0, Gains.pad[6]),
        SoundChoice("신스 스트링", "Strings-Synth2.sf2", 0, Gains.pad[7]),
        SoundChoice("웜 스트링 (TOH)", TOH, 89, Gains.pad[8]),
        SoundChoice("느린 스트링 (TOH)", TOH, 49, Gains.pad[9]),
        SoundChoice("스윕 패드 (TOH)", TOH, 95, Gains.pad[10]),
        SoundChoice.NONE,
    )
    val leads = listOf(
        SoundChoice("플루트 (GeneralUser)", null, 73, Gains.lead[0]),
        SoundChoice("플루트 (TOH)", TOH, 73, Gains.lead[1]),
        SoundChoice("피아노 (YDP 그랜드)", "YDP-Grand.sf2", 0, Gains.lead[2]),
        SoundChoice("피아노 (GeneralUser)", null, 0, Gains.lead[3]),
        SoundChoice("바이올린 (TOH)", TOH, 40, Gains.lead[4]),
        SoundChoice("오보에 (MuseScore)", MS, 68, Gains.lead[5]),
        SoundChoice("클라리넷 (MuseScore)", MS, 71, Gains.lead[6]),
    )
    val basses = listOf(
        SoundChoice("핑거 베이스 (GeneralUser)", null, 33, Gains.bass[0]),
        SoundChoice("피크 베이스 (GeneralUser)", null, 34, Gains.bass[1]),
        SoundChoice("프렛리스 베이스 (GeneralUser)", null, 35, Gains.bass[2]),
        SoundChoice("콘트라베이스 (GeneralUser)", null, 32, Gains.bass[3]),
        SoundChoice("핑거 베이스 (MuseScore)", MS, 33, Gains.bass[4]),
        SoundChoice("일렉 베이스 (TOH)", TOH, 33, Gains.bass[5]),
        SoundChoice("콘트라베이스 (TOH)", TOH, 32, Gains.bass[6]),
        SoundChoice.NONE,
    )
    val drumKits = listOf(
        SoundChoice("스탠다드 (GeneralUser)", null, 0, Gains.drums[0], percussion = true),
        SoundChoice("룸 (GeneralUser)", null, 8, Gains.drums[1], percussion = true),
        SoundChoice("재즈 (GeneralUser)", null, 32, Gains.drums[2], percussion = true),
        SoundChoice("브러시 (GeneralUser)", null, 40, Gains.drums[3], percussion = true),
        SoundChoice("스탠다드 (MuseScore)", MS, 0, Gains.drums[4], percussion = true),
        SoundChoice("룸 (MuseScore)", MS, 8, Gains.drums[5], percussion = true),
        SoundChoice("스탠다드 (TOH)", TOH, 0, Gains.drums[6], percussion = true),
        SoundChoice("브러시 (TOH)", TOH, 40, Gains.drums[7], percussion = true),
        SoundChoice.NONE,
    )

    /** 메뉴 순서: 가이드 멜로디 · 건반 · 베이스 · 패드 · 드럼 */
    val menus: Map<NoteEvent.Part, List<SoundChoice>> = mapOf(
        NoteEvent.Part.MELODY to leads, NoteEvent.Part.PIANO to pianos, NoteEvent.Part.BASS to basses,
        NoteEvent.Part.PAD to pads, NoteEvent.Part.DRUMS to drumKits,
    )

    /** 초기값(맥과 같음): 멜로디 피아노(YDP) · 건반 Salamander 그랜드(sfz, 사용자 선택 12/16) · 핑거 베이스(GeneralUser) · 느린 스트링(MuseScore) · 스탠다드 드럼(GeneralUser) */
    val defaults: Map<NoteEvent.Part, SoundChoice> = mapOf(
        NoteEvent.Part.MELODY to leads[2], NoteEvent.Part.PIANO to pianos[5], NoteEvent.Part.BASS to basses[0],
        NoteEvent.Part.PAD to pads[2], NoteEvent.Part.DRUMS to drumKits[0],
    )
}
