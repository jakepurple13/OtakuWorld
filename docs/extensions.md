# Extensions

An extension is a small add-on that connects the app to one website. Install one extension per
site you want to read or watch from.

## Install your first extension

On iPhone and iPad there is no catalog, so
[import a JavaScript or TypeScript extension](#import-a-javascript-or-typescript-extension)
instead. On Android and desktop:

1. Open the app and go to **Extensions** in the bottom bar (on desktop, the Home tab).
2. Tap **Get extensions**.
3. Browse the catalog, pick a source, and tap **Install**.
4. If the extension shows **untrusted**, tap **Trust**. Only trust extensions from repos you
   chose to add.
5. Go to **Browse**. Content from that source shows up there.

On AnimeWorld TV, extensions are in **Settings › Sources and extensions › Extensions**. See
[Add extensions](setup/animeworld-tv.md#add-extensions).

## Adding a repo (a list of extensions)

Community extension lists are called *repos*. Repos work on Android, Android TV, and
desktop, not on iPhone or iPad. To add one on a phone, tablet, or computer:

1. Go to **Extensions** › **⋮** menu › **Custom repos**.
2. Paste the repo link and tap **Add**.
3. Its extensions appear under **Get extensions**.

OtakuWorld doesn't host or recommend any third-party repo. Find them through each project's own
community.

## Import a JavaScript or TypeScript extension

This works the same on Android, desktop, iPhone, and iPad. AnimeWorld TV can't import scripts.

1. Go to **Settings › Sources & Extensions › View Extensions**.
2. Tap **+** at the top, or **Import extension** if no extensions are installed.
3. Choose one:
    - **Import from file…**: pick one `.js` or `.ts` file. If it came with a `.manifest.json`
      file, pick both at once.
    - **Import from URL…**: paste a link to a `.js` or `.ts` file that starts with `https://` or
      `http://`, then tap **Import**. Only the script is downloaded, so it must have its name and
      version written at the top.

The app checks the script before saving it. If it can't be used, you see the reason and nothing
is saved. If you already imported that extension, or another one with the same name, the app asks
before you **Replace** it. A script can't have the name of any other source you have. A script from a
link can be up to 4 MB.

An imported extension stays after you restart the app. To remove it, find it in the list, open
the **⋮** menu on its row, and tap **Uninstall**. A script that no longer loads is listed with
the reason and a **Remove** button.

Only import scripts from people you trust. A script chooses which web addresses the app loads.

## Extension types

| Type                          | Works in       | Android | Desktop | iPhone & iPad | What you install          |
|-------------------------------|----------------|---------|---------|---------------|---------------------------|
| **OtakuWorld catalog**        | All apps       | ✅       | ✅       | ❌             | Built into the app        |
| **Mihon / Tachiyomi**         | MangaWorld     | ✅       | ✅ ¹     | ❌             | Extension APK from a repo |
| **Aniyomi**                   | AnimeWorld     | ✅       | ✅ ¹     | ❌             | Extension APK from a repo |
| **CloudStream**               | AnimeWorld     | ✅       | ✅ ¹     | ❌             | `.cs3` plugin from a repo |
| **LNReader**                  | NovelWorld     | ✅       | ✅       | ❌             | `.js` plugin from a repo  |
| **JavaScript / TypeScript**   | All apps       | ✅       | ✅       | ✅             | `.js` or `.ts` file       |

¹ On desktop, sources that need a Cloudflare check, an Android web view, or their own settings
screen don't work yet. The app converts Android extensions for desktop by itself; you don't need
to do anything.

On Android, extension APKs install like any other app, so you may see an install prompt for each
one. That's normal.

## LNReader plugins

NovelWorld runs plugins made for LNReader, a novel reader for Android. You don't need LNReader
itself. They work on Android and desktop, not on iPhone or iPad.

1. Go to **Extensions** › **⋮** menu › **Custom repos**, tap **Add repo**, paste the link to the
   repo's plugin list, and tap **Add**. The link has to start with `https://`.
2. Under **Get extensions**, install a plugin.
3. Tap **Trust** on the plugin, then **Trust** again to confirm.

!!! warning "Trust covers the whole repo"
    A plugin is code that runs inside NovelWorld. When you trust one plugin, every plugin from that
    repo can run, including ones you install later and future updates. Only trust repos you know.

Some plugins have settings, such as a server address or a login. Open them with **Settings** on the
plugin in **Extensions**.

What doesn't work:

- Downloading chapters
- Sites that show a Cloudflare check, or that need you to log in on their web page
- Plugins that need a JavaScript feature called `BigInt`. They show **Failed to load**
- A few chapters, because their plugin needs a feature that the app's JavaScript engine blocks

If a plugin update moves to a new website address, its novels show up as new. Favorites you already
have still open, but chapters you already read there show as unread.

Removing a repo link keeps the plugins you installed from it, and the app still trusts that repo.

Android's cloud backup leaves out plugins and their settings, because they can hold logins. Install
your plugins again after you restore a backup.
