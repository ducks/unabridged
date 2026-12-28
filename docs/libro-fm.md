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
UUIDs and no provider credentials. Standalone links must work without cookies.
