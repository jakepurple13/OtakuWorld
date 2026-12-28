import XCTest

/// Walks through MangaWorld with its bundled example extension, so it needs a debug build and a network.
final class SmokeTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
    }

    func testReadsTheExampleAndKeepsAFavorite() {
        app.launch()
        finishOnboarding()

        // Browse
        let source = app.staticTexts["Example Manga"]
        XCTAssertTrue(source.waitForExistence(timeout: 20), "Browse doesn't show the example extension")
        let card = element("item_card")
        XCTAssertTrue(card.waitForExistence(timeout: 20), "Browse has no items")
        XCTAssertGreaterThan(card.frame.height, card.frame.width, "The cover isn't upright")
        screenshot("Browse")

        // Details
        card.tap()
        let chapter = element("chapter_row")
        XCTAssertTrue(chapter.waitForExistence(timeout: 20), "Details has no chapters")
        // The app may have run here before.
        let removeFavorite = app.buttons["Remove from Favorites"]
        if !removeFavorite.waitForExistence(timeout: 3) {
            app.buttons["Add to Favorites"].tap()
        }
        XCTAssertTrue(removeFavorite.waitForExistence(timeout: 5), "The item isn't a favorite")
        screenshot("Details")

        // Reader
        chapter.tap()
        XCTAssertTrue(element("reader_root").waitForExistence(timeout: 20), "The reader didn't open")
        waitForPicture()
        screenshot("Reader")
        element("reader_root").tap()
        XCTAssertTrue(element("reader_bar_surface").waitForNonExistence(timeout: 5), "The reader bar didn't hide")
        screenshot("Reader without bars")

        // Relaunch
        app.terminate()
        app.launch()
        let favorites = app.buttons["Favorites"]
        XCTAssertTrue(favorites.waitForExistence(timeout: 20), "The app didn't open on its home screen")
        favorites.tap()
        XCTAssertTrue(app.staticTexts["Example Item"].waitForExistence(timeout: 10), "The favorite is gone")
        screenshot("Favorites after relaunch")
    }

    /// Only a fresh install shows it.
    private func finishOnboarding() {
        let next = app.buttons["onb_next"]
        guard next.waitForExistence(timeout: 10) else {
            XCTAssertTrue(app.buttons["Favorites"].exists, "Neither onboarding nor the home screen appeared")
            return
        }
        for step in 1...10 where next.exists {
            screenshot("Onboarding \(step)")
            next.tap()
            // The button stays while the next step slides in.
            _ = next.waitForNonExistence(timeout: 1)
        }
        XCTAssertFalse(next.exists, "Onboarding didn't finish")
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

    private func element(_ testTag: String) -> XCUIElement {
        app.descendants(matching: .any)[testTag].firstMatch
    }

    private func screenshot(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
