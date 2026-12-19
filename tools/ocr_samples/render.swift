// Renders the team-written OCR sample images with macOS text shaping (correct Devanagari).
// Usage: swift tools/ocr_samples/render.swift <output folder>
import AppKit

let out = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "."

func render(_ text: String, font: NSFont, width: CGFloat, name: String, rotate: Int = 0, minHeight: CGFloat = 0) {
    let para = NSMutableParagraphStyle()
    para.lineSpacing = 10
    let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: NSColor.black, .paragraphStyle: para]
    let str = NSAttributedString(string: text, attributes: attrs)
    let margin: CGFloat = 48
    let bounds = str.boundingRect(with: NSSize(width: width - 2 * margin, height: 1_000_000),
                                  options: [.usesLineFragmentOrigin, .usesFontLeading])
    let height = max(ceil(bounds.height) + 2 * margin, minHeight)
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(width), pixelsHigh: Int(height),
                               bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    rep.size = NSSize(width: width, height: height)
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    NSColor.white.setFill()
    NSRect(x: 0, y: 0, width: width, height: height).fill()
    str.draw(with: NSRect(x: margin, y: margin, width: width - 2 * margin, height: height - 2 * margin),
             options: [.usesLineFragmentOrigin, .usesFontLeading])
    NSGraphicsContext.restoreGraphicsState()
    var image = rep
    if rotate != 0 {
        // Turn the pixels, as a camera held sideways would, so the text is not upright.
        let w = rotate % 180 == 0 ? rep.pixelsWide : rep.pixelsHigh
        let h = rotate % 180 == 0 ? rep.pixelsHigh : rep.pixelsWide
        let r = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: w, pixelsHigh: h, bitsPerSample: 8,
                                 samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB,
                                 bytesPerRow: 0, bitsPerPixel: 0)!
        r.size = NSSize(width: w, height: h)
        NSGraphicsContext.saveGraphicsState()
        let ctx = NSGraphicsContext(bitmapImageRep: r)!
        NSGraphicsContext.current = ctx
        let t = NSAffineTransform()
        t.translateX(by: CGFloat(w) / 2, yBy: CGFloat(h) / 2)
        t.rotate(byDegrees: CGFloat(rotate))
        t.translateX(by: -CGFloat(rep.pixelsWide) / 2, yBy: -CGFloat(rep.pixelsHigh) / 2)
        t.concat()
        rep.draw()
        NSGraphicsContext.restoreGraphicsState()
        image = r
    }
    let data = name.hasSuffix(".jpg")
        ? image.representation(using: .jpeg, properties: [.compressionFactor: 0.9])!
        : image.representation(using: .png, properties: [:])!
    try! data.write(to: URL(fileURLWithPath: out + "/" + name))
    print(name, image.pixelsWide, "x", image.pixelsHigh)
}

let latin = NSFont(name: "Helvetica", size: 44)!
let deva = NSFont(name: "Kohinoor Devanagari", size: 44) ?? NSFont(name: "Devanagari Sangam MN", size: 44)!

let english = """
DEMO SAMPLE (written by Team Yukthi)
Congratulations! Your instant loan of Rs 50,000 is approved by QuickCash Lending.
Pay Rs 999 processing fee now to release the money today.
Install our app from https://example.invalid/quickcash.apk and share the OTP.
"""
let hindi = """
डेमो नमूना (टीम युक्ति द्वारा लिखा गया)
बधाई हो! आपका ₹50,000 का लोन मंजूर हो गया है।
पैसा आज ही पाने के लिए पहले ₹999 प्रोसेसिंग फीस भेजें।
अपना OTP किसी को न बताएं, बस हमें भेजें।
"""
var chat = "DEMO SAMPLE: long chat screenshot (written by Team Yukthi)\n\n"
for i in 1...45 {
    chat += i % 9 == 0
        ? "Agent: Pay Rs 3,000 today or we will call everyone in your contacts. (\(i))\n\n"
        : "Friend: Message number \(i). See you at the station at six.\n\n"
}

render(english, font: latin, width: 1080, name: "english_scam.png")
render(hindi, font: deva, width: 1080, name: "hindi_scam.png")
render(english, font: latin, width: 1080, name: "rotated_english.jpg", rotate: 90)
render(chat, font: NSFont(name: "Helvetica", size: 38)!, width: 1080, name: "tall_chat.png")
render(" ", font: latin, width: 1080, name: "blank.png", minHeight: 2400)
