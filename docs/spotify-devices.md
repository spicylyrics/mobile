# Spotify on other devices

Optional: the lyrics can follow **Spotify playing on another device**, such as a computer, a TV or a speaker. It is off until you connect it, and it is not made or endorsed by Spotify.

## Why

Spicy reads the media session of the player on the phone. When Spotify plays on a computer, the Spotify app on the phone shows that too, but it can stop following after a while and stay on an old song. Connected, the app asks Spotify's [Web API](https://developer.spotify.com/documentation/web-api) instead, so the Spotify app on the phone can stay closed.

## Set it up

You need Spotify Premium: Spotify asks for it from the owner of a developer app, and for its playback controls.

1. Install the app and allow notification access, as in the [install guide](install.md).
2. Open **Settings → Advanced → Spotify on other devices**.
3. If the page shows **Connect Spotify** straight away, the build brings its own Client ID: go to step 6. That only works for accounts its owner has added.
4. Tap **Open** to go to the [Spotify dashboard](https://developer.spotify.com/dashboard) and create an app. Any name works. Under **Redirect URIs**, paste the link **Copy** gives you: `spicylyrics://callback`. Then save.
5. Copy the app's **Client ID** into the page. Never paste the client secret: the app doesn't need it.
6. Tap **Connect**, sign in in the browser and tap **Agree**. You come back to the app.

Play something in Spotify on another device. The lyrics screen names that device when you touch it; **Show the device** can keep the name on screen, or hide it.

**Other people:** an app of this kind is for personal, non-commercial use, by up to five accounts its owner adds under **User Management** in the dashboard. Everyone else makes their own app, with the same steps. Read Spotify's [developer policy](https://developer.spotify.com/policy) before you share a build: among other things it rules out combining Spotify with lyrics from another service, and visuals in time with its music.

## What to expect

- Songs, pauses, resumes and seeks on the other device show within about 3 seconds while music plays and during the first minute of a pause. After that, while it stays paused or nothing plays, it checks every 10 seconds.
- Play, pause, skip and seek in the app control the other device.
- Music playing on the phone itself comes first, unless the lyrics are already following another device: they stay with that one until it pauses.
- Podcasts and ads have no lyrics, so they count as nothing playing.
- Spotify ends every sign-in after 6 months. The page shows the date, and signing in again earlier starts a new 6 months.
- It only asks Spotify while the lyrics are on screen, floating window included.

## Privacy

The app talks to Spotify directly, and nothing about your account goes anywhere else.

- **It asks for two permissions:** reading what your account is playing and on which device (`user-read-playback-state`), and controlling it (`user-modify-playback-state`). It can't see your password, playlists or profile.
- **On the phone:** the Client ID and the sign-in are kept in the app's private storage. They stay out of settings backups, debug reports and logs.
- **To stop:** **Disconnect** forgets the sign-in on the phone. To take the permission back at Spotify too, remove the app at [spotify.com/account/apps](https://www.spotify.com/account/apps/).

The song itself is then looked up like any other: see [Privacy](../README.md#privacy) in the README.

## When something's wrong

The page says how the connection stands, and what to do about it.

| It says | What to do |
| --- | --- |
| **That isn't a Client ID** | Copy the 32 characters under **Client ID** on your app's page in the dashboard |
| **Waiting for Spotify**, and the browser says `INVALID_CLIENT` | The Client ID or the redirect link doesn't match the dashboard. The link must be exactly `spicylyrics://callback` |
| **Not connected** | Permission was declined, or the sign-in didn't finish. Tap **Try again** |
| **Sign in again** | The 6 months are over, or the app was removed from your Spotify account |
| **Can't reach Spotify** | Check the internet. It keeps trying; the song on screen runs on until its end |
| **Paused until …** | Spotify's request limit was reached. It goes on by itself |
| **Spotify refused this account** | Add the account under **User Management**, and check that the app's owner has Premium |
| **Spotify doesn't know this Client ID** | The app was deleted from the dashboard. Disconnect, and connect with another Client ID |
| "Its controls need Spotify Premium" | Spotify refused a play, pause, skip or seek. Following the song still works |

If the lyrics follow the wrong player, look at **Player** under Settings → Advanced → More options: it should be this app's own ID while another device plays.

## How it works

`remote/` in the app module:

| File | What it does |
| --- | --- |
| `SpotifyAuth.kt` | Signing in with PKCE, without a client secret, and refreshing |
| `SpotifyApi.kt`, `SpotifyPlayback.kt` | The playback endpoints, and reading their answers |
| `RemotePoller.kt` | When to ask again |
| `RemoteCommand.kt` | What a command changes, and when an answer shows it |
| `BridgeSession.kt` | The app's own media session, filled with those answers |
| `SpotifyRemote.kt` | Ties them together while the lyrics show |
| `LinkStatus.kt` | How the connection stands, in words |

The rest of the app follows that session like any player's. [Architecture](architecture.md) has the detail. Only documented Web API endpoints are used.
