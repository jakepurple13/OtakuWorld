import MangaWorldKit
import UIKit

@main
final class MangaWorldApp: OtakuApp {
    override func start(isDebug: Bool) -> () -> UIViewController {
        MangaIosAppKt.createMangaApp(isDebug: isDebug).viewController
    }
}
