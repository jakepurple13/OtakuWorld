# OtakuWorld setup

OtakuWorld isn't a separate app to install. It's the family name for MangaWorld, AnimeWorld, and
NovelWorld, and for the **OtakuWorld catalog** of extensions built into all three. The apps come
empty, so the first thing to set up is an extension.

## What you need

| Feature                                     | Where               | Needs           |
|---------------------------------------------|---------------------|-----------------|
| [Install extensions](#install-extensions)   | Android and desktop | Nothing extra   |
| [Add a repo](#add-a-repo)                   | Android and desktop | A repo link     |
| [Sync your devices](#sync-your-devices)     | Android and desktop | A free Supabase account |

## Install extensions

1. Open the app and go to **Extensions** in the bottom bar (on desktop, the Home tab).
2. Tap **Get extensions**.
3. Browse the catalog, pick a source, and tap **Install**.
4. If the extension shows **untrusted**, tap **Trust**. Only trust extensions from repos you
   chose to add.
5. Go to **Recent** or **All**. Content from that source shows up there.

=== "Android"

    Extension APKs install like any other app, so you may see an install prompt for each one.
    That's normal.

=== "Desktop"

    The app converts Android extensions for desktop by itself; you don't need to do anything.
    Sources that need a Cloudflare check, an Android web view, or their own settings screen don't
    work on desktop yet.

See [Extensions](../extensions.md) for every extension type and which app it works in.

## Add a repo

Community extension lists are called *repos*.

1. Go to **Extensions** › **⋮** menu › **Custom repos**.
2. Paste the repo link and tap **Add**.
3. Its extensions appear under **Get extensions**.

!!! note "No Custom repos in the menu?"
    Repos are for Mihon, Aniyomi, and CloudStream extensions. **Custom repos** only shows in apps
    that support those extensions (MangaWorld and AnimeWorld).

OtakuWorld doesn't host or recommend any third-party repo. Find them through each project's own
community.

## Sync your devices

Sync keeps your favorites, history, lists, notes, and read or watched chapters the same on all
your devices. It's optional. See [Set up sync](../sync.md).

## Problems

!!! warning "The app is empty"
    You need to install an extension first. Follow [Install extensions](#install-extensions).

!!! warning "A source shows nothing or an error"
    The website may be down or changed. Try another source, or check **Extensions** for an
    update.
