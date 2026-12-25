// 맥 앱(Swift) 기준 음 목록을 뽑는다. 맥 저장소 Sources/AccompCore의 Song·Chord·Conductor·Arranger를 그대로 함께 컴파일한다.
// 아래 Sequencer는 맥 Player.tick()·drumNotes()에서 음을 만드는 부분만 옮긴 것(사람처럼 흔들기·악기 끄기·예약 시각 제외).
// 사용: tools/golden/make_golden.sh
import Foundation

struct Sequencer {
    let song: Song
    var conductor: Conductor
    var arranger = Arranger()
    var lastBar: Int?
    var dynamics: Dynamics
    var transpose: Int
    var melodyOn: Bool
    var melodyOnly: Bool
    /// 연주 중 조 올리기(맥 Player.raiseKey): 새 구간이나 이동해 온 마디부터
    var liveShift = 0, pendingShift = 0

    /// 한 걸음: (마디 번호 또는 0=엔딩, 박 수, 음 목록). 곡이 끝났으면 nil
    mutating func step() -> (label: Int, beats: Double, events: [NoteEvent])? {
        guard let step = conductor.next() else { return nil }
        if pendingShift != 0, let n = step.bar, let last = lastBar, n != last + 1 || song.sections.contains(where: { $0.start == n }) {
            liveShift += pendingShift
            pendingShift = 0
        }
        let transpose = self.transpose + liveShift
        switch step {
        case .bar(let number):
            let bar = song.bar(number)
            let accompaniment = arranger.notes(for: bar, transpose: transpose, dynamics: dynamics) + drumNotes(number, bar)
            let melody = arranger.melody(song.melodyNotes(number), transpose: transpose)
            let holds = song.holds(inBar: number)
            let events = holds.reduce((melodyOnly ? [] : accompaniment) + melody.filter { melodyOn || melodyOnly || !$0.attack }) { $1.apply(to: $0) }
            return (number, Double(bar.beats) + holds.reduce(0) { $0 + $1.extra }, events)
        case .partial(let number, let from):
            let bar = song.bar(number)
            let accompaniment = arranger.notes(for: bar, transpose: transpose, dynamics: dynamics) + drumNotes(number, bar)
            let melody = arranger.melody(song.melodyNotes(number), transpose: transpose)
            let f = Double(from) + song.leadingRest(bar: number, from: Double(from)) // 맥 Player: 시작 지점의 앞 쉼표 건너뜀
            let holds = song.holds(inBar: number).filter { $0.end > f }
            let all = holds.reduce((melodyOnly ? [] : accompaniment) + melody.filter { _ in melodyOn || melodyOnly }) { $1.apply(to: $0) }
            let events = all.compactMap { n -> NoteEvent? in
                guard n.start + n.length > f + 1e-6 else { return nil }
                var m = n
                if m.start < f { m.length -= f - m.start; m.start = f; m.attack = true }
                m.start -= f
                return m
            }
            return (number, Double(bar.beats) - f + holds.reduce(0) { $0 + $1.extra }, events)
        case .ending:
            let events = arranger.ending(key: song.key, transpose: transpose) + (dynamics == .soft ? [] : Arranger.drumEnding())
            return (0, 4.0, events)
        }
    }

    private mutating func drumNotes(_ number: Int, _ bar: Bar) -> [NoteEvent] {
        defer { lastBar = number }
        let crash = lastBar.map { song.sectionName(ofBar: $0) != song.sectionName(ofBar: number) || $0 + 1 != number } ?? false
        let held = song.holds(inBar: number).contains { $0.end > Double(bar.beats) - 1 } // 마지막 박이 페르마타면 필인 없음
        let fill = !held && (conductor.isSectionEnd(number) || conductor.willJumpAfterCurrent)
        return Arranger.drums(beats: bar.beats, dynamics: dynamics, fill: fill, crash: crash)
    }
}

func partName(_ p: NoteEvent.Part) -> String {
    switch p { case .piano: "piano"; case .bass: "bass"; case .pad: "pad"; case .melody: "melody"; case .drums: "drums" }
}

let args = CommandLine.arguments
let spec = try JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: args[1]))) as! [String: Any]
let songURL = URL(fileURLWithPath: args[2])
let song = try Song.load(from: songURL)
let maxSteps = spec["maxSteps"] as! Int

func sectionBar(_ k: Int) -> Int { song.sections[k < 0 ? song.sections.count + k : k].start }

var outScenarios: [[String: Any]] = []
for sc in spec["scenarios"] as! [[String: Any]] {
    let actions = sc["actions"] as! [[String: Any]]
    let start = sc["start"] as? [String: Any]
    let usesCue = start?["cue"] != nil || actions.contains { $0["op"] as? String == "cue" }
    if usesCue && (song.cues ?? []).isEmpty { continue }

    var seq = Sequencer(song: song, conductor: Conductor(song: song, intro: (sc["intro"] as! Bool) && start == nil),
                        dynamics: Dynamics(rawValue: sc["dynamics"] as! Int)!, transpose: sc["transpose"] as! Int,
                        melodyOn: sc["melodyOn"] as! Bool, melodyOnly: sc["melodyOnly"] as! Bool)
    if let start {
        if let k = start["section"] as? Int { seq.conductor.request(bar: sectionBar(k), atPhraseEnd: false) }
        if let k = start["cue"] as? Int { let cue = song.cues![k]; seq.conductor.request(bar: cue.bar, atPhraseEnd: false, fromBeat: song.startBeat(of: cue)) }
    }
    var steps: [[String: Any]] = []
    for i in 0..<maxSteps {
        for a in actions where a["at"] as! Int == i {
            switch a["op"] as! String {
            case "request": seq.conductor.request(bar: sectionBar(a["section"] as! Int), atPhraseEnd: a["phrase"] as! Bool)
            case "loop": seq.conductor.loop = a["on"] as! Bool
            case "dynamics": seq.dynamics = Dynamics(rawValue: a["value"] as! Int)!
            case "cancel": seq.conductor.cancel()
            case "keyUp": seq.pendingShift = a["value"] as! Int
            case "ending": seq.conductor.requestEnding()
            case "cue": let cue = song.cues![a["index"] as! Int]; seq.conductor.request(bar: cue.bar, atPhraseEnd: false, fromBeat: song.startBeat(of: cue))
            default: fatalError("모르는 op")
            }
        }
        guard let s = seq.step() else { break }
        steps.append(["bar": s.label, "beats": s.beats, "events": s.events.map {
            [partName($0.part), Int($0.note), Int($0.velocity), $0.start, $0.length, $0.attack, $0.release] as [Any]
        }])
    }
    var out = sc
    out["steps"] = steps
    outScenarios.append(out)
}
let result: [String: Any] = ["song": songURL.lastPathComponent, "scenarios": outScenarios]
let data = try JSONSerialization.data(withJSONObject: result, options: [.sortedKeys])
try data.write(to: URL(fileURLWithPath: args[3]))
print("\(songURL.lastPathComponent): 시나리오 \(outScenarios.count)개, 걸음 \(outScenarios.map { ($0["steps"] as! [Any]).count })")
