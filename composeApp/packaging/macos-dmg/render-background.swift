// Renders the Nightreel DMG window background at 1x and 2x.
// usage: swift render.swift <out-dir>
import AppKit

let W: CGFloat = 640, H: CGFloat = 400
// Icon centres in Finder coordinates (origin top-left); must match the .scpt.
let appCenter = CGPoint(x: 170, y: 190), appsCenter = CGPoint(x: 470, y: 190)

func rgb(_ hex: UInt32, _ a: CGFloat = 1) -> NSColor {
    NSColor(srgbRed: CGFloat((hex >> 16) & 0xff) / 255, green: CGFloat((hex >> 8) & 0xff) / 255,
             blue: CGFloat(hex & 0xff) / 255, alpha: a)
}

func render(scale: CGFloat, to path: String) {
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(W * scale), pixelsHigh: Int(H * scale),
                               bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                               colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    rep.size = NSSize(width: W, height: H) // 72 dpi at 1x, 144 dpi at 2x
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    let ctx = NSGraphicsContext.current!.cgContext
    // Flip to top-left origin so coordinates match Finder icon positions.
    ctx.translateBy(x: 0, y: H); ctx.scaleBy(x: 1, y: -1)

    // Night sky base.
    NSGradient(colors: [rgb(0x0E1024), rgb(0x090A16), rgb(0x05050C)])!
        .draw(in: NSRect(x: 0, y: 0, width: W, height: H), angle: 90)

    // Brand glows behind each icon (cyan → violet → magenta, from the app icon).
    func glow(_ c: CGPoint, _ r: CGFloat, _ color: NSColor) {
        NSGradient(colors: [color, color.withAlphaComponent(0)])!
            .draw(fromCenter: c, radius: 0, toCenter: c, radius: r, options: [])
    }
    glow(appCenter, 170, rgb(0x2EC5E8, 0.20))
    glow(appsCenter, 170, rgb(0xC0307A, 0.18))
    glow(CGPoint(x: W / 2, y: 190), 140, rgb(0x7B4FD6, 0.12))

    // Deterministic star field, kept clear of the icon areas.
    var seed: UInt64 = 0x9E3779B97F4A7C15
    func rnd() -> CGFloat { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return CGFloat(seed >> 33) / CGFloat(1 << 31) }
    for _ in 0..<90 {
        let p = CGPoint(x: rnd() * W, y: rnd() * H)
        if hypot(p.x - appCenter.x, p.y - appCenter.y) < 90 || hypot(p.x - appsCenter.x, p.y - appsCenter.y) < 90 { continue }
        let r = 0.4 + rnd() * 1.0
        rgb(0xFFFFFF, 0.15 + rnd() * 0.45).setFill()
        NSBezierPath(ovalIn: NSRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)).fill()
    }

    // Gradient arrow from the app to Applications.
    let arrowY: CGFloat = 190, x0: CGFloat = 248, x1: CGFloat = 392
    ctx.saveGState()
    let shaft = NSBezierPath()
    shaft.move(to: CGPoint(x: x0, y: arrowY)); shaft.line(to: CGPoint(x: x1 - 6, y: arrowY))
    shaft.lineWidth = 3; shaft.lineCapStyle = .round
    let dash: [CGFloat] = [1, 9]; shaft.setLineDash(dash, count: 2, phase: 0)
    ctx.addPath(shaft.cgPath); ctx.replacePathWithStrokedPath(); ctx.clip()
    NSGradient(colors: [rgb(0x2EC5E8, 0.9), rgb(0x7B4FD6, 0.9), rgb(0xD63C8A, 0.9)])!
        .draw(in: NSRect(x: x0, y: arrowY - 3, width: x1 - x0, height: 6), angle: 0)
    ctx.restoreGState()
    let head = NSBezierPath()
    head.move(to: CGPoint(x: x1 - 14, y: arrowY - 10)); head.line(to: CGPoint(x: x1, y: arrowY))
    head.line(to: CGPoint(x: x1 - 14, y: arrowY + 10))
    head.lineWidth = 3; head.lineCapStyle = .round; head.lineJoinStyle = .round
    rgb(0xD63C8A, 0.95).setStroke(); head.stroke()

    // Finder always draws icon labels in black, so give them light pills to sit on.
    let labelY: CGFloat = 272
    for c in [appCenter, appsCenter] {
        rgb(0xF2F3FF, 0.88).setFill()
        NSBezierPath(roundedRect: NSRect(x: c.x - 58, y: labelY - 11, width: 116, height: 22), xRadius: 11, yRadius: 11).fill()
    }

    // Text (drawn unflipped so glyphs are upright).
    func text(_ s: String, size: CGFloat, weight: NSFont.Weight, color: NSColor, centerY: CGFloat, kern: CGFloat = 0) {
        let attrs: [NSAttributedString.Key: Any] = [.font: NSFont.systemFont(ofSize: size, weight: weight),
                                                    .foregroundColor: color, .kern: kern]
        let str = NSAttributedString(string: s, attributes: attrs)
        let sz = str.size()
        ctx.saveGState(); ctx.translateBy(x: 0, y: H); ctx.scaleBy(x: 1, y: -1)
        str.draw(at: CGPoint(x: (W - sz.width) / 2, y: H - centerY - sz.height / 2))
        ctx.restoreGState()
    }
    text("Nightreel", size: 30, weight: .semibold, color: rgb(0xF2F3FF), centerY: 52, kern: 0.5)
    text("Drag Nightreel into Applications to install", size: 13, weight: .regular,
         color: rgb(0xB8BCD9, 0.85), centerY: 330)

    NSGraphicsContext.restoreGraphicsState()
    try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: path))
}

let out = CommandLine.arguments[1]
render(scale: 1, to: "\(out)/bg.png")
render(scale: 2, to: "\(out)/bg@2x.png")
