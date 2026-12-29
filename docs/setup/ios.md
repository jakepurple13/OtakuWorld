# iPhone & iPad

MangaWorld, AnimeWorld, and NovelWorld have iPhone and iPad versions. They need iOS 17 or newer.
They aren't in the App Store, so you *sideload* them: you install the app file yourself, or let a
store app such as AltStore or SideStore do it.

!!! warning "Not tested on a real device yet"

    These versions have only been run in Apple's iPhone and iPad simulators on a Mac. Nobody has
    confirmed that they install or run on a real iPhone or iPad. If you try it, please
    [tell us how it went](https://github.com/jakepurple13/OtakuWorld/issues).

## Before you start

With a free Apple ID, Apple sets limits on sideloaded apps:

- An app stops opening after **7 days** unless it is refreshed. AltStore and SideStore can refresh
  it for you.
- Only **3** sideloaded apps can be active at a time. SideStore counts itself as one of them, so
  only two of the three OtakuWorld apps fit next to it. AltStore is a sideloaded app too, so it may
  take one of the three as well.
- There is also a limit on how many app IDs you can register in a week.

The details are in AltStore's pages on
[activating apps](https://faq.altstore.io/altstore-classic/activating-apps) and
[app IDs](https://faq.altstore.io/altstore-classic/app-ids), and in the
[SideStore FAQ](https://docs.sidestore.io/docs/faq).

!!! note

    The store link below and the stable `.ipa` files start with the first stable release that
    includes iOS builds. Before that release, the link doesn't load and the latest release has no
    `.ipa` files to download. Nightly releases can have `.ipa` files earlier, once nightly builds
    include iOS.

## Install with AltStore or SideStore

1. Set up the store app by following its own guide. Both need a computer to get started.
    - AltStore Classic: [macOS](https://faq.altstore.io/altstore-classic/how-to-install-altstore-macos)
      or [Windows](https://faq.altstore.io/altstore-classic/how-to-install-altstore-windows). It
      also needs [AltServer](https://faq.altstore.io/altstore-classic/altserver) on your computer
      to install and refresh apps. AltStore PAL can't install these apps.
    - SideStore: [prerequisites](https://docs.sidestore.io/docs/installation/prerequisites) and
      [install](https://docs.sidestore.io/docs/installation/install).
2. In the store app, add this link as a source. This is usually done from its **Sources** tab:

    ```text
    https://github.com/jakepurple13/OtakuWorld/releases/latest/download/altstore.json
    ```

3. Install MangaWorld, AnimeWorld, or NovelWorld from the OtakuWorld source.

For the exact steps in your store app, follow its own guide:
[AltStore](https://faq.altstore.io/altstore-classic/your-altstore) or
[SideStore](https://docs.sidestore.io/docs/advanced/app-sources).

The source lists stable versions only. New versions show up in the store app.

## Install an IPA file yourself

1. Open the [latest release](https://github.com/jakepurple13/OtakuWorld/releases/latest) on your
   iPhone or iPad and download the file for the app you want from **Assets**:
   `mangaworld-ios-<version>.ipa`, `animeworld-ios-<version>.ipa`, or
   `novelworld-ios-<version>.ipa`. `<version>` is the version number, such as `34.1.0`.
2. Add the file to AltStore or SideStore, usually from its **My Apps** tab. See the
   [AltStore](https://faq.altstore.io/altstore-classic/your-altstore) or
   [SideStore](https://docs.sidestore.io/docs/faq) guides.

Once nightly builds include iOS, they have IPA files too. Nightly releases are on the
[releases page](https://github.com/jakepurple13/OtakuWorld/releases), dated and marked
**Pre-release**. The files aren't signed, so your sideloading tool signs them with your Apple ID
when it installs them.

## Add an extension

The apps come empty. On iPhone and iPad, only **JavaScript and TypeScript** extensions work, and
you import them yourself. There is no extension catalog, and extensions made for Android (APK
files and CloudStream plugins) don't work.

1. Go to **Settings › Sources & Extensions › View Extensions**. On a new install, the
   **Add extensions** button on the Browse screen takes you there too.
2. Tap **+**, or **Import extension** if the list is empty.
3. Choose **Import from file…** or **Import from URL…**.

See [Import a JavaScript or TypeScript extension](../extensions.md#import-a-javascript-or-typescript-extension)
for the details, or [write your own](../js_ts_extension.md).

## What isn't on iPhone and iPad yet

- **Watching anime.** AnimeWorld lets you browse, search, and open shows and their episode lists.
  Tapping an episode says that playback isn't available on iOS yet.
- Downloading chapters or episodes
- Checking for new chapters or episodes, and notifications about them
- Backup and restore. If you delete an app, its favorites and history go with it
- Cloud sync and accounts. There is no Firebase in these builds
- Locking the app or a list with Face ID, Touch ID, or a passcode
- AI features and translation
- Casting and widgets
- Extension catalogs and custom repos
- Scanning QR codes. You can still show a QR code to share a title
- The **Libraries Used** list in About
- Installing updates from inside the app. The update screen opens the release page instead
