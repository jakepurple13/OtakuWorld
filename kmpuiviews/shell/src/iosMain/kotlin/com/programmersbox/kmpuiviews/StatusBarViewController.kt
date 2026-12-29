package com.programmersbox.kmpuiviews

import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIStatusBarAnimation
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController

/** Shows [content] full size. iOS asks a view controller about the status bar, and Compose's own can't be told. */
internal class StatusBarViewController(private val content: UIViewController) : UIViewController(nibName = null, bundle = null) {
    private var hidden = false

    fun setStatusBarHidden(hidden: Boolean) {
        if (this.hidden == hidden) return
        this.hidden = hidden
        // The bar only moves with preferredStatusBarUpdateAnimation inside an animation.
        UIView.animateWithDuration(0.25) { setNeedsStatusBarAppearanceUpdate() }
    }

    override fun prefersStatusBarHidden(): Boolean = hidden

    override fun preferredStatusBarUpdateAnimation(): UIStatusBarAnimation = UIStatusBarAnimation.UIStatusBarAnimationSlide

    @OptIn(ExperimentalForeignApi::class)
    override fun viewDidLoad() {
        super.viewDidLoad()
        addChildViewController(content)
        content.view.setFrame(view.bounds)
        content.view.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        view.addSubview(content.view)
        content.didMoveToParentViewController(this)
    }
}
