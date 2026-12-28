import XCTest

final class NovelSmokeTests: SmokeTestCase {
    func testReadsTheExampleAndKeepsAFavorite() {
        openExample(from: "Example Novel")
        addToFavorites()

        openReader()
        XCTAssertTrue(text(containing: "The lighthouse keeper woke before the sun").waitForExistence(timeout: 20), "The chapter has no text")
        screenshot("Reader")

        relaunchAndFindFavorite()
    }
}
