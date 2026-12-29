import XCTest

/// The steps every app's smoke test shares. They use the app's bundled example extension, so they need a
/// debug build and a network.
class SmokeTestCase: XCTestCase {
    let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
    }

    /// Launches the app and goes from Browse, which has to show `source`, to the example's Details.
    func openExample(from source: String) {
        app.launch()
        finishOnboarding()

        XCTAssertTrue(app.staticTexts[source].waitForExistence(timeout: 20), "Browse doesn't show the example extension")
        let card = element("item_card")
        XCTAssertTrue(card.waitForExistence(timeout: 20), "Browse has no items")
        XCTAssertGreaterThan(card.frame.height, card.frame.width, "The cover isn't upright")
        screenshot("Browse")

        card.tap()
        XCTAssertTrue(element("chapter_row").waitForExistence(timeout: 20), "Details has no chapters")
    }

    func addToFavorites() {
        // The app may have run here before.
        let removeFavorite = app.buttons["Remove from Favorites"]
        if !removeFavorite.waitForExistence(timeout: 3) {
            app.buttons["Add to Favorites"].tap()
        }
        XCTAssertTrue(removeFavorite.waitForExistence(timeout: 5), "The item isn't a favorite")
        screenshot("Details")
    }

    /// Opens the example's only chapter in the reader.
    func openReader() {
        element("chapter_row").tap()
        XCTAssertTrue(element("reader_root").waitForExistence(timeout: 20), "The reader didn't open")
    }

    func relaunchAndFindFavorite() {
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

    func element(_ testTag: String) -> XCUIElement {
        app.descendants(matching: .any)[testTag].firstMatch
    }

    func text(containing text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    func screenshot(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
