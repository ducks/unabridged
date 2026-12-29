# Libro.fm source decision

The [personal library](https://libro.fm/user/library) requires a browser login.
[File download help](https://support.libro.fm/support/solutions/articles/48000695426-how-do-i-download-audiobook-files-to-listen-on-my-computer-)
describes the consumer workflow. Use Files and prefer one M4B when available,
otherwise save all MP3 archives. The browser manages download and recovery.

[librofm 1.1.1](https://pypi.org/project/librofm/) client.py uses password-based token
exchange, Bearer access, v7 library pages from 1 through total_pages, ISBN for
manifest and packaged M4B lookups and separate streaming GETs. ISBN is a useful
edition hint, with no verified stability guarantee for purchases.
[librofm-downloader](https://github.com/burntcookie90/librofm-downloader)
supports MP3 fallback. Its port 8080 API belongs to the downloader.

These are community observations. I found no documented authorization for
third-party native login, browser redirect registration, stable purchase ID,
URL renewal contract, guaranteed ranges, strong validators or trusted checksums.
No account tested. The original failure stage is unknown. Unabridged uses local
UUIDs for imported books. Standalone links must work without cookies.

## Follow-up investigation

[OperaLibre's Android client](https://github.com/donovanmontoya/OperaLibre/blob/main/apps/web/android/app/src/main/java/com/operalibre/mobile/LibroDevicePlugin.java)
and [device importer](https://github.com/donovanmontoya/OperaLibre/blob/main/apps/web/src/libroDevice.ts)
show another community implementation. It exchanges an email and password
for a bearer token and sends an app-version header. It requests numbered
v10 library pages beginning with 1, deduplicates by ISBN, requests packaged
M4B by ISBN and falls back to the ordered parts of a v10 download manifest.
The [import instructions](https://donovanmontoya.github.io/OperaLibre/libro.html)
describe retrying with fresh file URLs. Renewing a signed file URL is separate
from refreshing the login token. Neither guarantees the same audio bytes.

These observations update the older v7/v9 examples. No provider approval,
browser sign-in with PKCE, refresh-token contract or account-specific
compatibility was established. [OAuth security guidance §2.4](https://www.rfc-editor.org/rfc/rfc9700.html#section-2.4)
rules out the password grant for new clients. Ask Libro.fm whether independent
native clients can register a redirect URI and request read-only library
and download access. No sign-in or private account requests were made.

## Experimental login in Unabridged

The optional sign-in in Preferences uses the community-observed password grant. It is a
legacy compatibility experiment outside current OAuth recommendations. A
browser-based authorization code flow with PKCE would let Libro.fm handle
passwords directly if they offer client registration.

One explicit submission sends JSON to https://libro.fm/oauth/token over
HTTPS. The app identifies itself as Unabridged. It does not copy the official
app version, retry failed logins, follow redirects or use browser cookies.
Provider restrictions, MFA and API changes may prevent this from working.
The secure dialog keeps credentials out of saved instance state and the app
does not log the request, response or provider error text.

Only the access token persists, encrypted with AES-GCM under an Android
Keystore key in no-backup storage. On explicit request the token is sent only
to the first v10 library page. The app displays the number of entries and
discards the page. It never sends that token to audio hosts. A library 401
clears the session. Sign-out deletes the local key and ciphertext. Server-side
revocation and token renewal are unverified. No real credentials were tested.

## Check a purchased book without handing over account access

On your computer sign into the [library](https://libro.fm/user/library) yourself.
If Files offers a copyable M4B download link, copy it and run
`python3 tools/check_audio_link.py` from the repository root. Paste only at the
hidden prompt. Treat the link like a password. Keep it out of chat, shell
arguments, screenshots and issues. Clear the clipboard after use.

The check makes up to two HTTPS GETs to that URL, reading up to 16 body bytes
each. It sends no cookies, follows no redirects and prints no URL or header
values. A server can ignore Range and start sending the full file. Two matching
206 responses with a strong ETag are evidence for short-range reuse only.
They do not prove that the full file plays or that a renewed URL can resume.
If the check works, try the fresh direct link under Add book in Unabridged.
If it redirects, requires a session, or returns a webpage, use browser download
and Files import. That outcome only describes the particular link tested.

Offline checks use synthetic responses. Run
`python3 -m unittest discover -s tools -p test_check_audio_link.py`.
