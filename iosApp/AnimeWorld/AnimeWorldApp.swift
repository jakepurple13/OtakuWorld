import AnimeWorldKit
import UIKit

@main
final class AnimeWorldApp: OtakuApp {
    override func start(isDebug: Bool) -> () -> UIViewController {
        AnimeIosAppKt.createAnimeApp(isDebug: isDebug).viewController
    }
}
