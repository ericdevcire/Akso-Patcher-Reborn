// Sends a Program Change or a CC to the Akso board (or to another MIDI output of the Mac).
//
//   swift outils/midi_envoi.swift list
//   swift outils/midi_envoi.swift pc <channel 1-16> <program 0-127>
//   swift outils/midi_envoi.swift cc <channel 1-16> <number 0-127> <value 0-127>
//
// By default, the output used is the first whose name contains "akso".
// To choose another one: MIDI_OUTPUT="name" swift outils/midi_envoi.swift ...
import CoreMIDI
import Foundation

func name(_ e: MIDIEndpointRef) -> String {
    var s: Unmanaged<CFString>?
    MIDIObjectGetStringProperty(e, kMIDIPropertyDisplayName, &s)
    return (s?.takeRetainedValue() as String?) ?? "?"
}

func outputs() -> [(MIDIEndpointRef, String)] {
    (0..<MIDIGetNumberOfDestinations()).map { i in
        let d = MIDIGetDestination(i)
        return (d, name(d))
    }
}

func fail(_ m: String) -> Never {
    FileHandle.standardError.write((m + "\n").data(using: .utf8)!)
    exit(1)
}

func number(_ s: String, _ lo: Int, _ hi: Int, _ what: String) -> UInt8 {
    guard let v = Int(s), v >= lo, v <= hi else { fail("\(what): \(lo) to \(hi) expected, got \"\(s)\"") }
    return UInt8(v)
}

let usage = "usage: list | pc <channel> <program> | cc <channel> <number> <value>"
let a = Array(CommandLine.arguments.dropFirst())
if a.isEmpty || a[0] == "list" || a[0] == "liste" {
    for (_, n) in outputs() { print(n) }
    if a.isEmpty { print("\n" + usage) }
    exit(0)
}

var bytes: [UInt8]
switch a[0] {
case "pc" where a.count == 3:
    bytes = [0xC0 | (number(a[1], 1, 16, "channel") - 1), number(a[2], 0, 127, "program")]
case "cc" where a.count == 4:
    bytes = [0xB0 | (number(a[1], 1, 16, "channel") - 1), number(a[2], 0, 127, "number"), number(a[3], 0, 127, "value")]
default:
    fail(usage)
}

let env = ProcessInfo.processInfo.environment
let filter = (env["MIDI_OUTPUT"] ?? env["MIDI_SORTIE"] ?? "akso").lowercased()
guard let (dest, dname) = outputs().first(where: { $0.1.lowercased().contains(filter) }) else {
    fail("no MIDI output containing \"\(filter)\". Outputs: \(outputs().map { $0.1 })")
}

var client = MIDIClientRef()
var port = MIDIPortRef()
MIDIClientCreate("midi_envoi" as CFString, nil, nil, &client)
MIDIOutputPortCreate(client, "output" as CFString, &port)

var list = MIDIPacketList()
let packet = MIDIPacketListInit(&list)
_ = MIDIPacketListAdd(&list, MemoryLayout<MIDIPacketList>.size, packet, 0, bytes.count, bytes)
let err = MIDISend(port, dest, &list)
if err != noErr { fail("send failed (\(err))") }
Thread.sleep(forTimeInterval: 0.1)
print("sent to \(dname): " + bytes.map { String(format: "%02X", $0) }.joined(separator: " "))
