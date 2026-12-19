// Renders the team-written Telugu OCR samples (Phase 5 evaluation) with macOS text shaping.
// Usage: swift tools/ocr_samples/telugu/render_telugu.swift <output folder>
// Writes te_01.png ... te_12.png and truth.tsv (file name, tab, exact text drawn).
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

// All messages were written by the team for this test. None comes from a development or holdout set.
let samples: [(String, String, CGFloat, NSColor, NSColor, NSColor?)] = [
    ("మీ లోన్ ఆమోదించబడింది. ముందుగా ప్రాసెసింగ్ ఫీజు ₹999 చెల్లించండి.", "KohinoorTelugu-Regular", 40, .black, .white, nil),
    ("ఈ లింక్ నుంచి యాప్ డౌన్‌లోడ్ చేసుకోండి. OTP మాకు పంపండి.", "TeluguSangamMN", 38, .black, .white, nil),
    ("మీరు ఈరోజు డబ్బు కట్టకపోతే మీ కాంటాక్ట్‌లందరికీ మెసేజ్ పంపుతాం.", "KohinoorTelugu-Regular", 36, .black, .white,
     NSColor(red: 0.86, green: 0.97, blue: 0.78, alpha: 1)),
    ("మీ ఫోటోలు అందరికీ పంపిస్తాం. వెంటనే చెల్లించండి.", "TeluguMN", 40, .white, NSColor(white: 0.07, alpha: 1), nil),
    ("డాక్యుమెంట్లు లేకుండా 5 నిమిషాల్లో లోన్. ఇప్పుడే అప్లై చేయండి.", "KohinoorTelugu-Medium", 34, .black, .white, nil),
    ("మీ KYC గడువు ముగిసింది. వెంటనే అప్‌డేట్ చేయండి.", "TeluguSangamMN", 36, .black, NSColor(white: 0.95, alpha: 1),
     .white),
    ("పోలీస్ కేసు పెడతాం. మీ ఇంటికి వస్తాం.", "KohinoorTelugu-Regular", 32, .black, .white, nil),
    ("రేపు సాయంత్రం సినిమాకి వెళ్దామా?", "KohinoorTelugu-Regular", 40, .black, .white,
     NSColor(red: 0.86, green: 0.97, blue: 0.78, alpha: 1)),
    ("అమ్మ ఫోన్ చేసింది, ఇంటికి త్వరగా రా.", "TeluguMN", 36, .white, NSColor(white: 0.07, alpha: 1),
     NSColor(white: 0.18, alpha: 1)),
    ("మీ EMI ₹2,500 రేపు చెల్లించాలి. మా అధికారిక యాప్ ద్వారా చెల్లించండి.", "KohinoorTelugu-Regular", 34, .black, .white, nil),
    ("Sir mee loan approve ayindi. ముందుగా ₹1500 ఫీజు కట్టండి.", "KohinoorTelugu-Regular", 36, .black, .white, nil),
    ("నమస్తే అన్నా.\nమీ లోన్ బాకీ ఇంకా ఉంది.\nఈరోజు సాయంత్రం లోపు కట్టకపోతే మీ ఆఫీస్‌కి ఫోన్ చేస్తాం.\nమీ కుటుంబానికి కూడా చెబుతాం.",
     "KohinoorTelugu-Regular", 30, .black, .white, NSColor(white: 0.93, alpha: 1)),
]
var truth = ""
for (i, s) in samples.enumerated() {
    let name = String(format: "te_%02d", i + 1)
    render(s.0, font: s.1, size: s.2, name: name, fg: s.3, bg: s.4, bubble: s.5)
    truth += "\(name).png\t\(s.0.replacingOccurrences(of: "\n", with: "\\n"))\n"
}
try! truth.write(toFile: "\(out)/truth.tsv", atomically: true, encoding: .utf8)
