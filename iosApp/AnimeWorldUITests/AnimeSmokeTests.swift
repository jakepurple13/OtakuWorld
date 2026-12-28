import XCTest

final class AnimeSmokeTests: SmokeTestCase {
    func testSaysPlaybackIsUnavailableAndKeepsAFavorite() {
        openExample(from: "Example Anime")
        addToFavorites()

        let episode = element("chapter_row")
        episode.tap()
        XCTAssertTrue(text(containing: "Playback isn't available on iOS yet").waitForExistence(timeout: 5), "No banner about playback")
        screenshot("Playback banner")
        XCTAssertTrue(episode.isHittable, "The episode led away from Details")

        relaunchAndFindFavorite()

        // An episode that didn't play must not count as watched.
        app.buttons["Settings"].tap()
        tapRow("Library")
        tapRow("History")
        XCTAssertTrue(app.staticTexts["No history yet"].waitForExistence(timeout: 10), "The episode is in History")
        screenshot("History")
    }

    private func tapRow(_ title: String) {
        let row = text(containing: title)
        XCTAssertTrue(row.waitForExistence(timeout: 10), "No \(title) row")
        row.tap()
    }
}
