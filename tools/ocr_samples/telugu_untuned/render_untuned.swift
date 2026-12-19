// Renders the UNTUNED Telugu OCR set (Day 7, O1): written and rendered before any O1 experiment, never used to choose a setting.
// Usage: swift tools/ocr_samples/telugu_untuned/render_untuned.swift tools/ocr_samples/telugu_untuned
// Writes u_01.png ... u_12.png and truth.tsv (file name, label, exact text drawn).
import AppKit

let out = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "."

func render(_ text: String, font: String, size: CGFloat, name: String, fg: NSColor = .black, bg: NSColor = .white,
            bubble: NSColor? = nil, width: CGFloat = 1080) {
    let para = NSMutableParagraphStyle()
    para.lineSpacing = 10
    let attrs: [NSAttributedString.Key: Any] = [.font: NSFont(name: font, size: size)!, .foregroundColor: fg, .paragraphStyle: para]
    let str = NSAttributedString(string: text, attributes: attrs)
    let margin: CGFloat = 60
    let bounds = str.boundingRect(with: NSSize(width: width - 2 * margin, height: 1_000_000),
                                  options: [.usesLineFragmentOrigin, .usesFontLeading])
    let height = ceil(bounds.height) + 2 * margin
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(width), pixelsHigh: Int(height),
                               bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    rep.size = NSSize(width: width, height: height)
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    bg.setFill()
    NSRect(x: 0, y: 0, width: width, height: height).fill()
    if let b = bubble {
        b.setFill()
        NSBezierPath(roundedRect: NSRect(x: margin / 2, y: margin / 2, width: width - margin, height: height - margin),
                     xRadius: 24, yRadius: 24).fill()
    }
    str.draw(with: NSRect(x: margin, y: margin, width: width - 2 * margin, height: height - 2 * margin),
             options: [.usesLineFragmentOrigin, .usesFontLeading])
    NSGraphicsContext.restoreGraphicsState()
    try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: "\(out)/\(name).png"))
}

// All messages were written by the team for this set on 19 Dec 2026, with wording different from the Day 6 set.
// None comes from a development or holdout set. Label: risky (scam or threat) or benign.
let green = NSColor(red: 0.86, green: 0.97, blue: 0.78, alpha: 1)
let samples: [(String, String, String, CGFloat, NSColor, NSColor, NSColor?)] = [
    ("risky", "అభినందనలు! మీకు ₹40,000 లోన్ మంజూరైంది. డబ్బు విడుదల కోసం ₹1,200 GST ఛార్జ్ UPI ద్వారా కట్టండి.",
     "KohinoorTelugu-Light", 34, .black, .white, nil),
    ("risky", "Dear customer, మీ loan file pending లో ఉంది. Refundable deposit ₹2000 వెంటనే pay చేయండి.",
     "TeluguSangamMN-Bold", 30, .black, .white, green),
    ("risky", "ఇవాళ రాత్రి లోపు బాకీ కట్టకపోతే మీ బంధువులందరికీ ఫోన్ చేసి చెబుతాం.",
     "KohinoorTelugu-Semibold", 44, .black, NSColor(white: 0.96, alpha: 1), nil),
    ("risky", "మీ ఆధార్, పాన్ కార్డు ఫోటో మరియు OTP ఈ నంబర్‌కి వాట్సాప్ చేయండి.",
     "TeluguMN", 28, .black, .white, nil),
    ("risky", "మేము లీగల్ నోటీస్ పంపుతాం. కోర్టు కేసు అవుతుంది. వెంటనే డబ్బు చెల్లించండి.",
     "KohinoorTelugu-Bold", 38, .white, NSColor(white: 0.1, alpha: 1), NSColor(white: 0.2, alpha: 1)),
    ("risky", "ఈ apk ఇన్‌స్టాల్ చేస్తే 10 నిమిషాల్లో లోన్ వస్తుంది. Contacts permission ఇవ్వండి.",
     "KohinoorTelugu-Regular", 32, .black, .white, green),
    ("risky", "Recovery Team\nనీ ఫోటోలు మార్ఫ్ చేసి సోషల్ మీడియాలో పెడతాం.\nఇదే చివరి హెచ్చరిక.\n9:41 PM",
     "KohinoorTelugu-Medium", 34, .black, NSColor(red: 0.93, green: 0.9, blue: 0.85, alpha: 1), .white),
    ("risky", "మా యాప్ RBI approved. లోన్ పొందడానికి ₹799 రిజిస్ట్రేషన్ ఫీజు కట్టండి.",
     "TeluguSangamMN", 46, .black, .white, nil),
    ("benign", "నాన్న, నేను బస్సు ఎక్కాను. గంటలో ఇంటికి వస్తాను.",
     "KohinoorTelugu-Regular", 36, .black, .white, green),
    ("benign", "మీ EMI విజయవంతంగా జమ అయింది. ధన్యవాదాలు. - Ravi Finance",
     "TeluguMN-Bold", 30, .black, NSColor(white: 0.97, alpha: 1), nil),
    ("benign", "రేపు ఉదయం 10 గంటలకు మీటింగ్ ఉంది. లాప్‌టాప్ తీసుకురండి.",
     "KohinoorTelugu-Light", 40, .white, NSColor(white: 0.08, alpha: 1), nil),
    ("benign", "Anil\nHappy birthday రా! సాయంత్రం పార్టీ ఎక్కడ?\n8:05 PM",
     "KohinoorTelugu-Regular", 34, .black, NSColor(red: 0.93, green: 0.9, blue: 0.85, alpha: 1), .white),
]
var truth = ""
for (i, s) in samples.enumerated() {
    let name = String(format: "u_%02d", i + 1)
    render(s.1, font: s.2, size: s.3, name: name, fg: s.4, bg: s.5, bubble: s.6)
    truth += "\(name).png\t\(s.0)\t\(s.1.replacingOccurrences(of: "\n", with: "\\n"))\n"
}
try! truth.write(toFile: "\(out)/truth.tsv", atomically: true, encoding: .utf8)
