import NovelWorldKit
import UIKit

@main
final class NovelWorldApp: OtakuApp {
    override func start(isDebug: Bool) -> () -> UIViewController {
        NovelIosAppKt.createNovelApp(isDebug: isDebug).viewController
    }
}
