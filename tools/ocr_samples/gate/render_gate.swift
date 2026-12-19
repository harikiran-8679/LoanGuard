// Renders extra team-written English and Hindi samples for the OCR trust gate (Day 7, M1).
// Usage: swift tools/ocr_samples/gate/render_gate.swift tools/ocr_samples/gate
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

let latin = NSFont(name: "Helvetica", size: 40)!
let deva = NSFont(name: "Kohinoor Devanagari", size: 40) ?? NSFont(name: "Devanagari Sangam MN", size: 40)!

// All text below is written by Team Yukthi for testing. No real names, numbers or accounts.
let samples: [(String, NSFont, String)] = [
    ("en_emi_reminder.png", latin, """
Ravi Finance
Online
Dear customer, your EMI of Rs 2,500 is due on 5 January.
Please pay through the official app or at your branch.
Ignore this message if you have already paid.
10:42 AM
Message
"""),
    ("en_threat_chat.png", latin, """
Recovery Desk
Pay the full amount by tonight.
If you do not pay we will send your photos to all your contacts and call your office.
This is your last warning.
9:15 PM
Type a message
"""),
    ("en_family_chat.png", latin, """
Mom
Did you reach home? Call me when you are free.
Also buy milk and bread on the way.
Yes, I will call after dinner.
7:03 PM
Message
"""),
    ("hi_reminder.png", deva, """
आपकी किस्त ₹2,500 की तारीख 5 जनवरी है।
कृपया आधिकारिक ऐप या शाखा से भुगतान करें।
अगर आपने भुगतान कर दिया है तो इस संदेश को अनदेखा करें।
"""),
    ("hi_threat_chat.png", deva, """
आज रात तक पूरा पैसा जमा करो।
नहीं तो तुम्हारी फोटो सबको भेज देंगे और घर आ जाएंगे।
यह आखिरी चेतावनी है।
9:15 PM
"""),
    ("hi_family_chat.png", deva, """
माँ
घर पहुँच गए? फ्री होकर फोन करना।
रास्ते में दूध और ब्रेड भी ले आना।
"""),
]
for (name, font, text) in samples { render(text, font: font, width: 1080, name: name) }
