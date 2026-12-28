# How Unabridged keeps a book

The single Kotlin app targets API 36 with minSdk 34. Android 14 is the floor
for user-initiated data transfer jobs. Supporting older phones would require
another scheduling path in Transfers.schedule and DownloadJob. There is no
boot receiver, periodic polling or Play Services dependency.

## Ownership and recovery

Room exposes a transactional Shelf through Flow. Book metadata, edition,
source volume, audio part, chapter, current attempt, position and bookmarks
have separate tables. A part is identified by its volume UUID and stable slot.
Changing playlist order changes only its ordinal. Re-select the same edition
and volume order to retain positions. There is no cross-edition matching.

The picker requests persistable access. Open with and Share may provide only
temporary access. Local copies start immediately in the app process. If the
grant expires, select the unfinished files again. Input URIs and URLs live in
private no-backup sidecars until success or cancellation. There is no analytics
or crash reporting SDK. Standalone requests have no cookie jar and cannot
downgrade from HTTPS. Debug allows the loopback fixture.

The visible download action schedules a UIDT job. A per-edition lock serializes
writers. Each attempt has a generation checked during streaming and again
under the control lock before publication. A stop invalidates the generation.
Android may kill the process without onStopJob. At startup the app compares
Room, pending jobs and private storage. An interrupted transfer without a job
needs an explicit Resume. Paused transfers remain stopped. A finished directory
can be indexed again after death between rename and Room commit.

The HTTP engine requests identity encoding. It checks strong ETag, If-Range,
offset, end and total before appending. A full response replaces staging. A
matching 416 can complete a full file. Replacement links restart the affected
volume since ETags can be local to a resource. Retryable failures get up to
four retries with exponential jitter. Long Retry-After periods require a later
user retry. Authorization errors require a new link. See
[RFC 9110 §14](https://www.rfc-editor.org/rfc/rfc9110.html#section-14).

The engine streams to a private partial file with a space reserve, checks
length, verifies a supplied SHA-256 representation digest and probes decoder
support and duration. Without a trusted digest the checks cannot establish
authenticity or rule out every damaged frame. ZIP audio is extracted to generated
numeric names after path, type, duplicate, count and size checks. The limits
are 4096 entries and 8 GiB expanded per archive. Selected tracks must pass CRC
and probe checks. The archive and expansion coexist during verification.
Single files are renamed into a work directory after probing. The directory
is renamed within the same filesystem before its parts are committed.

## Playback

The MediaSessionService owns ExoPlayer, focus and noisy-device handling.
Compose sends commands via a MediaController. The session writes positions
in order every three seconds while playing and on discontinuities, pause and
speed changes. No playlist starts automatically after cold launch. Seeking
maps elapsed book time to an ordered part and offset. The timer lives in the
playback process. Embedded chapter parsing supports Nero chpl and referenced
QuickTime text tracks with standard sample tables. Unsupported layouts fall
back to the continuous track. Cover and narrator depend on available tags.

See Android's [UIDT guide](https://developer.android.com/develop/background-work/background-tasks/uidt)
and [MediaSessionService guide](https://developer.android.com/media/media3/session/background-playback).
