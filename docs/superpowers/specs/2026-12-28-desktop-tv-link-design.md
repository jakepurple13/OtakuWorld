# Desktop to TV link: design

Date: 2026-12-28
Status: awaiting approval
Mockup (approved 2026-12-28): https://claude.ai/artifact/PUA7KtYX3hnZBtVzwo8PKa

## Intent

The AnimeWorld phone app can link to the AnimeWorld TV app, play on it, control it and type for it. The desktop app gets
the same. A computer has no camera for the TV's QR code, so it finds the TV on the network, and the user links the two by
comparing a number.

## Goals

- Find open TV apps on the local network, on macOS, Windows and Linux.
- Link once per TV. After that the desktop connects by itself while it is in use.
- Play a streamed or a downloaded episode on the TV, with its subtitles and from the current position.
- A chip in the toolbar of every tab opens the remote.
- Type for the TV from the keyboard.
- Settings › TV lists the TVs.

## Non-goals

- Chromecast (`2026-12-03-desktop-casting-design.md` on `worktree-animeworld-desktop-casting-support` stays a design of
  its own).
- Sending the setup or a backup between the computer and the TV.
- Playing on when the desktop app quits. Quitting stops the TV.
- MangaWorld and NovelWorld. They must not get any of this code or UI.

## Approaches

1. **Match a number (chosen).** Both sides agree on a key over the network, then show six digits that depend on it. Nothing
   to type, and a listener learns nothing.
2. **Type the TV's code on the computer.** Six digits are too short to be a key: whoever records the connection could try
   all of them. It would need a password-authenticated key exchange, which Java doesn't have.
3. **Paste the content of the QR code.** Safe with today's protocol, but nobody can copy text from a TV.

## Linking

### The opening

`LINK_VERSION` stays 1. The byte after the version, today 0 (login) or 1 (QR code), gets a third value, 2 (match a number).
A TV app that doesn't know it closes the connection.

After the TV's "go on":

1. Desktop to TV: its public key `D` (P-256, uncompressed, 65 bytes), made for this connection only.
2. TV to desktop: its public key `T`, made for this connection only, and `SHA-256("animeworld link commit" | T | D | nT)`,
   where `nT` is 32 random bytes that stay secret for now.
3. Desktop to TV: `nD`, 32 random bytes.
4. TV to desktop: `nT`. The desktop ends the connection if it doesn't fit step 2.

Both sides then have:

- `transcript` = SHA-256 of everything said so far, in order, with the two hellos.
- **Number** = the first 8 bytes of `SHA-256("animeworld link number" | transcript)` as an unsigned number, modulo 1,000,000,
  shown as `482 913`.
- **Base key** = HKDF(ECDH secret, salt = `transcript`, info = `"animeworld link match"`). The encrypted channel is the one
  that exists.
- **Secret** that is stored = HKDF(ECDH secret, salt = `transcript`, info = `"animeworld link secret"`) as text. Together with
  the token it gives the key of later logins, as after a QR code.

Step 2 is why six digits are enough. Somebody in the middle has to choose before knowing what the numbers will be, so each
exchange gives them one chance in a million. They could still repeat exchanges with the TV, without ever asking the user, until
its number is the one the computer shows. So the TV limits the exchanges themselves, not only the questions (below).

A public key that isn't a point on the curve ends the connection.

### Both sides confirm

- The desktop shows the number with **It matches** and **Cancel**.
- The TV shows the computer's name, the number, **Link** and **Don't link**.
- The TV saves the computer once it has both answers, in any order, and only then sends the token.

The mockup had only the button on the TV. That isn't enough: a fake TV could answer "linked" without anybody comparing
anything, and would then get what the user plays and types.

### The question on the TV

- Focus starts on **Don't link**, and the buttons ignore presses for the first second. Otherwise an OK press meant for
  something else could let a stranger in. *(The mockup had the focus on Link.)*
- It never covers a video or an open text field. The desktop then says: "The TV is busy. Go to its home screen, then try
  again."
- One computer at a time, from the start of its exchange. The question goes away after 60 seconds, or when the computer hangs
  up.
- After **Don't link** or no answer, the same address has to wait a minute.
- Every exchange that was started and didn't end in a link counts, also one that ended before the question. After three in a
  row, the TV starts no other until its app is opened again. That makes three chances in a million at most.

The TV's settings list linked computers beside the phones and can remove them. The page is called "Linked devices".

## Finding the TV

- jmDNS (`org.jmdns:jmdns:3.6.5`, Apache-2.0) looks for `_animeworld._tcp.local.`, which the TV app sends already, with `id`
  and `ip` in it.
- It looks only while a window of the app has the focus (or for up to a minute without it, see Typing), the cast button's
  list is open, or the TV plays for this computer.
- It uses the network interfaces that are up and have a private IPv4 address, without loopback, point-to-point and known VPN
  or virtual ones.
- The announcement proves nothing. A linked TV still has to know its key, and a new one is checked by its number.
- macOS 15 and later ask the user for access to the local network. The packaged app says why, in its `Info.plist`.

## Playing

- `TvLinkPlayer`, `TvLink`, `TypeOnTv` and the media server are shared with the phone instead of written again.
- The player's cast button is always there. With no TV connected it opens the list; with one connected it plays the episode
  there at once.
- When the TV has the episode, the player closes: back if the tab has an earlier page, otherwise the tab closes. If it
  fails, the player stays and the message says why.
- While a TV is connected and plays, Play in Details and in Videos plays there, as on the phone.
- The chip shows the TV's name and a ring for the position. The remote has the title, the timeline, 10 seconds back and
  forward, play and pause, subtitles, the volume if the TV allows it, and Stop.
- Quitting sends Stop and waits at most 1 second.

## Typing

A banner "Living room TV is waiting for text" with **Type** opens a small panel with a text field. What is typed there
appears on the TV at once. It isn't shown while a video plays in the focused window, and comes back after the video if nobody
answered it.

The link usually ends 1 second after the app loses the focus. While the panel is open it stays for up to a minute, so that the
user can get a password from another app and go on in the same field. After the minute, or when the panel closes while the app
has no focus, the usual rule applies.

## Settings › TV

A row "TV" under Videos opens a page with the linked TVs, their state, **Link another TV**, and Remove for each. Removing
a TV that plays for this computer stops it first.

## Failures the user reads

| When | Text |
|---|---|
| No TV found after 8 s | "No TV found" and "Open AnimeWorld on your TV. The computer and the TV must be on the same network. A VPN or a firewall can hide the TV." It keeps looking |
| No local network | "Connect this computer to the same network as your TV." |
| The TV app doesn't know this way to link | "Update AnimeWorld on the TV first." |
| TV plays something or a field is open | "The TV is busy. Go to its home screen, then try again." |
| Another computer is asking, it has to wait, or three tries failed | "The TV isn't taking a new computer now. Wait a minute, or close and open AnimeWorld on the TV, then try again." |
| Declined, or no answer | "The TV wasn't linked." |
| `nT` doesn't fit | "Linking failed. Try again." |

## Left to the builder

How the files are split, and the exact motion, within the app's existing motion settings.
