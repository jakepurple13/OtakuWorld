import UIKit

/// The app delegate every app shares. Each app subclasses it to start its own Kotlin framework.
class OtakuApp: UIResponder, UIApplicationDelegate {
    fileprivate var makeRoot: (() -> UIViewController)?

    /// Starts the app's Kotlin side and returns what makes its UI. Called once per launch.
    func start(isDebug: Bool) -> () -> UIViewController {
        fatalError("Override start(isDebug:)")
    }

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        #if DEBUG
        makeRoot = start(isDebug: true)
        #else
        makeRoot = start(isDebug: false)
        #endif
        return true
    }
}

/// Named in every app's Info.plist.
final class OtakuSceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene, let app = UIApplication.shared.delegate as? OtakuApp else { return }
        let window = UIWindow(windowScene: scene)
        // It has to be the root itself. iOS asks only the root whether to hide the status bar.
        window.rootViewController = app.makeRoot?()
        window.makeKeyAndVisible()
        self.window = window
    }
}
