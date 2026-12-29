import XCTest

final class AnimeSmokeTests: SmokeTestCase {
    func testSaysPlaybackIsUnavailableAndKeepsAFavorite() {
        openExample(from: "Example Anime")
        addToFavorites()

        let episode = element("chapter_row")
        episode.tap()
        XCTAssertTrue(text(containing: "Playback isn't available on iOS yet").waitForExistence(timeout: 5), "No banner about playback")
        screenshot("Playback banner")
        // The banner comes in over the page, so give Details a moment before deciding it is gone.
        let hittable = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isHittable == true"), object: episode)
        XCTAssertEqual(XCTWaiter.wait(for: [hittable], timeout: 5), .completed, "The episode led away from Details")

        relaunchAndFindFavorite()

        // An episode that didn't play must not count as watched. Other titles may be in History from earlier runs.
        app.buttons["Settings"].tap()
        tapRow("Library")
        tapRow("History")
        let loaded = NSPredicate(format: "label == 'No history yet' OR label MATCHES '[1-9][0-9]* items?'")
        XCTAssertTrue(app.staticTexts.matching(loaded).firstMatch.waitForExistence(timeout: 10), "History didn't load")
        XCTAssertFalse(text(containing: "Example Item").exists, "The episode is in History")
        screenshot("History")
    }

    private func tapRow(_ title: String) {
        let row = text(containing: title)
        XCTAssertTrue(row.waitForExistence(timeout: 10), "No \(title) row")
        row.tap()
    }
}
