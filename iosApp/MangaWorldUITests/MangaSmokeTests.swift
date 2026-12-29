import XCTest

final class MangaSmokeTests: SmokeTestCase {
    func testReadsTheExampleAndKeepsAFavorite() {
        openExample(from: "Example Manga")
        addToFavorites()

        openReader()
        waitForPicture()
        screenshot("Reader")
        element("reader_root").tap()
        XCTAssertTrue(element("reader_bar_surface").waitForNonExistence(timeout: 5), "The reader bar didn't hide")
        screenshot("Reader without bars")

        relaunchAndFindFavorite()
    }

    /// The page is a photo without a label. The screen's left edge has one color until a page covers it,
    /// and moves while the page's placeholder shows, so this waits for many colors that stay the same.
    private func waitForPicture() {
        var last: [UInt32] = []
        for _ in 1...20 {
            let pixels = leftEdge()
            if pixels == last && Set(pixels).count > 40 { return }
            last = pixels
            sleep(1)
        }
        screenshot("Reader without a page")
        XCTFail("The page didn't load")
    }

    /// The left tenth of the screen, below the chapter heading and above the reader bar.
    private func leftEdge() -> [UInt32] {
        guard let screen = app.screenshot().image.cgImage else { return [] }
        let area = CGRect(x: 0, y: screen.height * 2 / 5, width: screen.width / 10, height: screen.height * 2 / 5)
        let width = 16
        let height = 128
        var pixels = [UInt32](repeating: 0, count: width * height)
        guard let edge = screen.cropping(to: area), let context = CGContext(
            data: &pixels, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
        ) else { return [] }
        context.draw(edge, in: CGRect(x: 0, y: 0, width: width, height: height))
        return pixels
    }
}
