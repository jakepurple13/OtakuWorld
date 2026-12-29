import XCTest

final class NovelSmokeTests: SmokeTestCase {
    func testReadsTheExampleAndKeepsAFavorite() {
        openExample(from: "Example Novel")
        addToFavorites()

        openReader()
        let chapterText = text(containing: "The lighthouse keeper woke before the sun")
        XCTAssertTrue(chapterText.waitForExistence(timeout: 20), "The chapter has no text")
        XCTAssertGreaterThanOrEqual(chapterText.frame.minY, app.buttons["Back"].frame.maxY, "The text starts behind the top bar")
        screenshot("Reader")

        relaunchAndFindFavorite()
    }
}
