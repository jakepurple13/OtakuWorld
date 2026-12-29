# AnimeWorld TV setup

AnimeWorld TV is AnimeWorld for your TV. It is a separate app, made for the remote. You can use it
alone, or link it with AnimeWorld on your phone or computer.

On the TV, the app is called **AnimeWorldTV**.

## What you need

- A TV, TV box, or streaming stick with **Android TV** or **Google TV**, and Android 9 or newer.
- At least one [extension](#add-extensions). The app comes without any anime.
- To link a phone: AnimeWorld on an Android phone, on the same Wi-Fi as the TV. This is optional.
- To link a computer: AnimeWorld for Desktop, on the same network as the TV. This is optional too.

## Install it

The app isn't in the TV's app store. You download one file from the
[latest release](https://github.com/jakepurple13/OtakuWorld/releases/latest) and install it.

| File                                    | Pick this if…                                                                   |
|-----------------------------------------|---------------------------------------------------------------------------------|
| `animeworldtv-release.apk`              | You're not sure. It can translate descriptions. It can send anonymous crash reports and usage stats, which you can turn off in **Settings › Privacy**. |
| `animeworldtv-no-firebase-release.apk`  | You want an app that never sends anything to Google. It can't translate descriptions. |

The two versions install as separate apps with separate data. Pick one and stick with it.

=== "Downloader app"

    This way needs only the TV.

    1. On the TV, install **Downloader** by AFTVnews from the TV's app store.
    2. Allow Downloader to install apps. See [Allow unknown apps](#allow-unknown-apps).
    3. Open Downloader and type the address of the file:

        ```text
        github.com/jakepurple13/OtakuWorld/releases/latest/download/animeworldtv-release.apk
        ```

        For the other version, the end is `animeworldtv-no-firebase-release.apk`.

    4. When the download is done, choose **Install**.

=== "USB drive"

    1. Download the file on a computer and copy it to a USB drive.
    2. Plug the drive into the TV.
    3. Open the drive with a file manager app on the TV. If the TV has none, install one from its
       app store.
    4. Choose the file. If the TV blocks it, allow the file manager to install apps. See
       [Allow unknown apps](#allow-unknown-apps).

=== "adb"

    This way needs a computer with
    [adb](https://developer.android.com/tools/adb), on the same network as the TV.

    1. On the TV, open the TV's settings and find **About**. Press OK on the build number seven
       times. This turns on **Developer options**.
    2. In **Developer options**, turn on **USB debugging**. Some TVs call it network debugging, or
       have **Wireless debugging** instead.
    3. Find the TV's IP address in its network settings.
    4. On the computer, run this with your TV's address, and accept the question on the TV:

        ```bash
        adb connect 192.168.1.50:5555
        adb install animeworldtv-release.apk
        ```

    With **Wireless debugging**, first choose **Pair device with pairing code** on the TV and run
    `adb pair` with the address and code it shows. Then use the address and port from the
    **Wireless debugging** page for `adb connect`.

### Allow unknown apps

Android asks before an app may install other apps. You allow it once for each app that installs
something: Downloader or your file manager for the first install, and later AnimeWorldTV itself for
extensions and updates.

Most of the time, the TV opens the right page for you. If it doesn't, open the TV's own settings and
look for **Install unknown apps** or **Unknown sources**, often under Apps or Security. On some TVs,
the page only shows up after you turn on **Developer options**.

## The first start

A new TV shows two buttons:

- **Set up with phone** shows a QR code. On your phone, open AnimeWorld, tap **Quick actions** (the
  bolt button on Browse), and tap **Scan QR code**. Then choose what to send and tap **Send**:

    - Extensions and repos
    - Favorites, lists and notes
    - Watch history and positions
    - Your sync account

    Keep AnimeWorld open on the phone until everything is sent. The TV asks about each extension
    before it installs it.

- **Set up with remote** starts right on the TV.

Either way, the TV then leads you through a few steps. It leaves out what your phone already sent:

1. **Make it yours:** the color of the app, the size of the covers, and color vision correction. Stay
   on a color for a moment or press OK to pick it.
2. **Plug in sources:** allow installs, add a repo, and pick extensions. See
   [Add extensions](#add-extensions).
3. **Set up the player:** the style of the controls and your subtitles.
4. **Bring your data:** sign in to sync, or restore a backup.
5. **Never miss an episode:** whether the app looks for new episodes, and whether it may notify you.
6. **Three things to try:** practice the remote on a sample.

The last page shows what is set. Press OK on a line to change it, or choose **Start watching**. You can
also choose **Skip setup** on any step. All of this is in **Settings** too.

If you close the app in the middle, the setup starts over the next time. What you already chose stays.

**To go through it again**, choose **Settings › About › Run setup again**. Nothing is deleted or reset.

### What the app asks for

| Permission             | What it is for                          | Without it                                      |
|------------------------|-----------------------------------------|-------------------------------------------------|
| Install unknown apps   | Installing Aniyomi extensions and app updates | CloudStream plugins still work. You can't install the others or update inside the app |
| Notifications          | Telling you about new episodes          | New episodes still show in **Updates**          |

Some TVs never show notifications from apps, even if you allow them.

## Add extensions

Extensions connect the app to sites. Go to **Settings › Sources and extensions › Extensions**.

1. Open **Catalog**, or **CloudStream** for CloudStream plugins.
2. Press OK on an extension to install it. The first time, the TV may ask you to allow installs. Go
   back and press OK on the extension again.
3. If an extension says **Untrusted**, it doesn't run yet. Press OK on it and choose **Trust**. For a
   CloudStream plugin, this trusts everything from its repo.

Extensions run their own code on your TV. Only trust ones whose maker you know.

**To add a repo** (a list of extensions), choose **Repos** on the same page, then **Add a repo
link**. Adding a repo also trusts the extensions it signs. OtakuWorld doesn't host or recommend any
third-party repo. See [Extensions](../extensions.md) for the types of extensions.

**To update or remove an extension**, open **Installed**. OK installs an update if there is one.
Hold OK for everything else, such as **Preferences** and **Uninstall**.

## Watch with the remote

Press Left until the side menu opens. It has **Home**, **Search**, **Browse**, **Library**,
**Updates**, **Downloads**, and **Settings**.

**Hold OK** on a title to add it to your favorites or to a list. Hold OK on an episode to mark it as
watched, bookmark it, or download it.

In the player, the keys do this:

| Key                        | While only the video shows           | While the controls show            |
|----------------------------|--------------------------------------|------------------------------------|
| OK                         | Pauses or plays                      | Presses the button you're on       |
| Left, Right                | Jump 10 seconds                      | Move between the buttons. On the timeline, they jump 10 seconds |
| Up                         | Shows the controls                   | Moves up to the timeline           |
| Down                       | Opens the list of episodes           | Moves down to the buttons          |
| Back                       | Leaves the player                    | Hides the controls                 |
| Rewind, Fast forward       | Jump 10 seconds                      | The same                           |
| Next, Previous             | Change the episode                   | The same                           |

The controls also have **Skip +1:30** for openings, **Subtitles**, and **Picture and speed**.
**Picture and speed** has the picture size, speed, audio track, and server. If your TV can run it,
**Upscaling** is there too.

Near the end of an episode, a 10 second countdown starts the next one. Choose **Stay** to stop it. To
turn it off for good, go to **Settings › Player › Autoplay next episode**.

## Link your phone

A linked phone can set up the TV, play episodes on it, and type for it.

1. On the TV, go to **Settings › Account and sync › Linked devices › Link a phone**. The TV shows a QR
   code.
2. On the phone, open AnimeWorld and go to **Settings › TV**.
3. Tap **Scan the code on your TV**.

!!! note "Three things have to be true"
    - AnimeWorld is **open on both** the phone and the TV. The phone can't open the app on the TV.
    - Both are on the **same Wi-Fi**. A TV with a network cable works too, if it is on the same
      network.
    - Both apps are from the **same release**. Update the older one.

**Play on the TV.** On the phone, tap the cast button and choose the TV marked **AnimeWorld TV**. The
episodes you play now open on the TV, and the phone is the remote.

**Type with the phone.** Open a text field on the TV, such as the search. The phone says that the TV is
waiting for text. Tap **Type**.

**Send your setup later.** On the phone, open **Settings › TV** and tap **Set up this TV**. Nothing is
deleted on the TV.

**Open on phone.** Hold OK on a title and choose **Open on phone** to get a QR code for it. This
doesn't need a linked phone.

To remove a phone, press OK on it in **Linked devices** and choose **Remove this device**.

## From your computer

AnimeWorld for Desktop can play episodes on the TV, control it, and type for it. That is all a linked
computer can do.

1. Open AnimeWorld on the TV and stay on its home screen.
2. On the computer, go to **Settings › TV** and click **Link a TV**. The cast button in the player
   works too. If macOS asks whether AnimeWorld may find devices on your local network, allow it.
3. Click your TV. The computer and the TV now show a number.
4. If the numbers are the same, click **It matches** on the computer and choose **Link** on the TV. If
   they aren't, cancel.

You do this once for each TV. After that, the computer connects by itself while you use AnimeWorld on
it and the app is open on the TV.

**Play on the TV.** Click the cast button in the player and choose the TV. The episode goes on where you
were, with its subtitles. Downloaded episodes work too. While the TV plays, the episodes you start on the
computer also open on the TV.

**The remote.** The toolbar shows the name of the TV while it plays. Click it for the timeline, pause, 10
seconds back and forward, subtitles, **Stop**, and the volume if the TV allows it. If you quit AnimeWorld
on the computer, the TV stops.

**Type with the computer.** Open a text field on the TV. The computer says that the TV is waiting for text.
Click **Type**, write, and click **Done**. You can switch to another app for up to a minute, for example to
copy a password from a password manager. After that, click **Type** again.

**Settings › TV** lists your linked TVs and shows which ones are open. You can link another TV or remove
one there. The TV keeps the computer in its list until you remove it in **Linked devices** too.

A computer can't send your setup to the TV or save its backups. Use your phone for that. AnimeWorld for
Desktop also can't cast to a Chromecast, only to AnimeWorld TV.

## Download episodes

Hold OK on an episode and choose **Download**. Finished episodes are in **Downloads** and play without
internet.

**To save on a USB drive**, plug it in, open **Downloads**, and choose **Save to**. This is for new
downloads. Saved episodes stay where they are. Some TVs don't let apps use USB drives. The drive isn't
in the list then.

**To make room**, choose **Free up space** in **Downloads**. The episodes you watched are already
picked. **Settings › Data › Free up space** also clears images, subtitles, and leftovers.

!!! warning
    Uninstalling the app also deletes its downloads, on the USB drive too.

## Sync with your other devices

Sync keeps your favorites, lists, and watched episodes the same on the TV and your phone. If you
don't have a sync account yet, [set up sync](../sync.md) first.

On the TV, go to **Settings › Account and sync › Sync account** and pick one:

- **Sign in with your phone:** on the phone, open **Settings › TV**, tap **Set up this TV**, and leave
  **Your sync account** on. You can turn the rest off. The phone has to be signed in to sync with an
  email and password.
- **Type it with the remote:** type the project address, the project key, your email, and your
  password. A linked device can type them for you.

**Sync now** and **What syncs** are on the same page. Your place in an episode and the TV's
**History** don't sync.

If you sign out, everything stays on the TV. It is added to the account that signs in next.

## Back up and restore

Go to **Settings › Data**.

- **Back up** saves to the TV, a USB drive, or a linked phone. For the phone, open AnimeWorld on it
  first. The phone asks where to save the file.
- **Restore** shows the backups on the TV and its USB drives. What you deleted since the backup comes
  back. What is newer on the TV stays.

**To use a backup from the phone app**, copy it on a computer to this folder on a USB drive, and plug
the drive into the TV:

- `Android/data/com.programmersbox.animeworldtv/files/Backups`
- For the no-firebase version: `Android/data/com.programmersbox.animeworldtv.noFirebase/files/Backups`

!!! warning
    Uninstalling the app also deletes the backups on the TV and its USB drives. Save one on your phone
    before you uninstall.

## Update the app

When a new version is out, **Home** shows an **App update** card. You can also check in
**Settings › About › App update**. Choose **Download and install**. Your data stays.

If the page shows **Allow installs** instead, choose that first and allow AnimeWorldTV to install
apps. The app closes for the update. Open it again from the TV's home screen.

You can also install the newer file over the old one, the same way as the first time.

## Set the screensaver

1. Go to **Settings › Appearance › Screensaver** and pick **Covers**, **Statistics**, or
   **History**. All of them have a clock.
2. Choose **Set as this TV's screensaver**. It opens the TV's settings. Choose **AnimeWorldTV** there.

If that page doesn't open, look for **Screensaver** or **Ambient mode** in the TV's own settings. Some
TVs only allow their own screensaver.

## AI features

Short summaries, mood suggestions, and searching your favorites by description can use an AI model
that runs on the TV. This needs a TV with **4 GB of memory**. Most TVs have less.

Go to **Settings › AI and translation**. If your TV can run it, turn on **Use AI features**, press OK
on a model, and choose **Download**. If it can't, the page says why. Everything else in the app works
without AI.

See [On-device AI](../ai.md) for more.

## What the TV doesn't have

- **Tracking** with AniList, MyAnimeList, and Kitsu.
- **Starting the TV app from the phone.** Open it with the remote first.
- **Lists that are locked** on your phone. They don't show on the TV.
- **The PIN lock.** Anyone who uses the TV can open the app.

## Problems

**The phone doesn't find the TV.** Check that AnimeWorld is open on both, and that both are on the same
Wi-Fi. A guest network often keeps devices apart. If Android asks about the local network, allow it.

**The computer doesn't find the TV.** Check these:

- AnimeWorld is open on the TV, and both are on the same network. A guest network often keeps devices
  apart.
- A VPN on the computer is off.
- The computer's firewall lets AnimeWorld use the local network. If an episode from the computer doesn't
  start on the TV, check this too.
- **macOS:** AnimeWorld is on in **System Settings › Privacy & Security › Local Network**.
- **Windows with Hyper-V:** if an **external** virtual switch uses the computer's network adapter,
  AnimeWorld can't find TVs. Use another type of switch, or link your phone instead.

**The phone or the TV says to update AnimeWorld.** Both apps have to be from the same release. Update
the one it names.

**The phone says that the TV doesn't know it anymore.** The phone was removed on the TV. Tap **Scan
again** and scan a new code.

**An extension doesn't install.** Allow AnimeWorldTV to install apps. See
[Allow unknown apps](#allow-unknown-apps). Then press OK on the extension again and confirm Android's
question.

**Home or Browse is empty.** Install an extension. If you already have one, open
**Settings › Sources and extensions › Extensions** and check that it doesn't say **Untrusted**.

**A title doesn't load, or an episode doesn't play.** The site may be down. Try again, or choose
**Other server** if the app offers it. On a title's page, **Find in other sources** looks for it
elsewhere.

**The app says "This source can't be downloaded".** Some sources stream in a way that the TV can't
save. Try another server or another source.

**The video stutters.** Go to **Settings › Player › Upscaling** and pick **Off**.

**The update doesn't install.** If the app says it is from somewhere else, the old one didn't come from
the GitHub release. Back up your data, uninstall the app, and install the new version.

**Something else?** See [Common problems](../faq.md).
