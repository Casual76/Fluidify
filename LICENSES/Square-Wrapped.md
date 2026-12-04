# The year's Wrapped: Square attribution, and the libraries not added

Fluidify's Wrapped (the home chip, its hub and the stories) is derived from **Square** by
Lelonio, Copyright (C) 2025-2026 Lelonio and contributors, licensed under
**GPL-3.0-or-later**, without warranty. The GPL text is the repository's root `LICENSE`; keep it,
and the corresponding source, when distributing this code.

Pinned upstream: <https://github.com/Lelonio/Square/tree/62633757> (2.12.0, 2 December 2026).
The Wrapped comes from commits `e5aff719` ("Add the year's Wrapped to home: its chip, its hub
and its stories") and `9ba54733` ("Probe binary spclient answers, home chips, browse pages and
the Wrapped", a developer probe that showed how the answer is shaped; nothing of it is copied).

## Files taken or adapted

| Fluidify | Square (at `62633757`) | What changed |
|---|---|---|
| `app/.../data/wrapped/WrappedFeed.kt` | `data/SpotifyWrapped.kt` (request, protobuf reading, stories) | Split from the network so it can be tested on the computer; no Rive animations read; a depth limit on the walk; the account's playlists read field by field instead of from the whole answer as one string; TalkBack text. |
| `app/.../data/wrapped/SpotifyWrapped.kt` | `data/SpotifyWrapped.kt` (`load`, `fetch`) | Through Fluidify's network policy (manual offline mode stops it); answer kept in memory for the account that asked only, forgotten at sign-out; size limit; nothing of the answer logged; asked only in season. |
| `app/.../data/wrapped/WrappedHub.kt` | `data/SpotifyBrowse.kt`, `ui/MainViewModel.kt` (`loadWrappedShelves`, `WRAPPED_PAGE`) | The browse page read the same way; the account's playlists named from what the app already holds (Fluidify has no `fetchPlaylistMetadata`). |
| `app/.../data/wrapped/WrappedSeason.kt` | — | Fluidify's own: the season window. |
| `app/.../data/wrapped/WrappedLoader.kt`, `app/.../ui/wrapped/WrappedFocusPolicy.kt` | — | Fluidify's own: when to ask again and for whom; when the stories' music holds the audio focus. |
| `app/.../ui/wrapped/WrappedStories.kt` | `ui/home/WrappedStories.kt` | Same gestures and words; drawn with the Fluid Engine (live background, type, motion, haptics); pause, mute, TalkBack actions, reduced motion, recommended timeout. |
| `app/.../ui/wrapped/WrappedAudio.kt` | `ui/home/WrappedStories.kt` (`StoryAudio`) | Preview fetched through the network policy and played from memory; focus asked only when there is music; mute; pause; hand-over to the player when the song pill is tapped. |
| `app/.../ui/wrapped/WrappedHome.kt`, `ui/home/HomeScreen.kt` (the chip) | `ui/home/HomeScreen.kt` (`WrappedChip`, `WrappedHero`, the `WRAPPED` feed) | The engine's chip and button; the engine's aurora instead of Spotify's Rive banner; Fluidify's colours. |

## Libraries Square added, and why Fluidify does without them

| Library | Licence | In Square | In Fluidify |
|---|---|---|---|
| [Rive Android](https://github.com/rive-app/rive-android) 11.16.3 | MIT (compatible with GPL-3.0) | Plays Spotify's own animated backgrounds (`.riv` files fetched from `campaigns-service.spotifycdn.com`) under the stories and in the home banner. | **Not added.** A native renderer in every APK to play files fetched from Spotify's servers at run time; the addresses of the banner are written by hand for 2026 only. The engine's live background (`FluidLiveBackgroundCanvas`) already draws a moving ground in the story's colours, stops with reduced motion and battery saver, and costs nothing new. |
| [Roboto Flex](https://github.com/googlefonts/roboto-flex) | OFL-1.1 (compatible with GPL-3.0 for bundling) | The stories' type, on the weight and width axes the feed names (1.7 MB font file). | **Not added.** The stories use the engine's type (Inter, already in the APK) at Spotify's sizes and weights; only the wide cut of the titles is lost. |

No new dependency, so nothing new to list in the app's licences page.
