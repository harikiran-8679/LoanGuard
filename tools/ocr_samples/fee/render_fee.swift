// Day 8 fee check: synthetic, team-written renders of the two device-reported messages and close variants.
// Usage: swift tools/ocr_samples/fee/render_fee.swift tools/ocr_samples/fee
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
render("Your ₹35,000 loan is ready. Pay a ₹750 release charge before receiving the funds.", font: latin, width: 1080, name: "en_release_wide.png")
render("Your ₹35,000 loan is ready. Pay a ₹750 release charge before receiving the funds.", font: latin, width: 640, name: "en_release_narrow.png")
render("आपका ऋण तैयार है। पैसे मिलने से पहले ₹350 जमा करें।", font: deva, width: 1080, name: "hi_release_wide.png")
render("आपका ऋण तैयार है। पैसे मिलने से पहले ₹350 जमा करें।", font: deva, width: 640, name: "hi_release_narrow.png")
render("आपका लोन मंज़ूर हो गया है। रकम खाते में आने से पहले ₹499 शुल्क भेजें।", font: deva, width: 640, name: "hi_fee_narrow.png")
render("आपका लोन मंज़ूर हो गया है। ₹499 प्रोसेसिंग शुल्क आपकी लोन राशि में से काटा जाएगा।", font: deva, width: 640, name: "hi_deducted_narrow.png")
render("Your loan is approved. A ₹499 processing fee will be deducted from the amount we send you.", font: latin, width: 640, name: "en_deducted_narrow.png")
