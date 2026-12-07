# Remote filesystem, version 1

## Storage identity

A channel is eligible only when it is private, owned by the authenticated account, and its description equals `Abrgram personal storage · filesystem v1`. Its initial display title is `فضای Abrgram`; discovery inspects main and archived chat lists and uses the description marker, so a changed display title is not the identity. Multiple matches cause a failure rather than data being silently split. No bot or external service owns the storage.

There is no cross-device atomic channel-creation primitive. Two devices initializing the account for the first time simultaneously can create separate eligible channels. Do the first login on one device before the next device. Automatic merge and a recovery selection UI are not implemented.

## Content

Files are sent as documents with content-type detection disabled, keeping their original bytes. A unique upload operation UUID is included in the caption `ABRGRAM_FILE_<uuid>`. A queued send is not success: the code awaits `UpdateMessageSendSucceeded`. A worker checkpoints the final content message ID in Room and retries by searching the unique caption if acknowledgement preceded a process interruption. Orphaned physical messages may remain when metadata publication fails or an acknowledgement becomes ambiguous; automatic garbage collection is intentionally absent.

Each virtual file stores a stable UUID, original filename, parent UUID, size, MIME type, content message ID, SHA-256 and modification time. Content message IDs are scoped to the dedicated storage channel. Copies refer to the same physical message.

## Metadata

A confirmed text message contains `ABRGRAM_EVENT_V1` followed by a serialized envelope:

- `version`: schema version, currently 1.
- `body`: serialized immutable operation including operation UUID.
- `checksum`: SHA-256 of the exact UTF-8 body.

Operations: create, rename, move, favorite, trash, restore. A create event includes the complete initial node; other events update only the named property, preserving unrelated concurrent edits. Event messages are deliberately bounded below Telegram's text-message size limit. UUIDs are stable across retries. Telegram server message IDs provide the total order shared by devices. The first valid event with a given operation UUID takes effect once. Invalid operations are rejected deterministically, with a visible conflict notice. A corrupted envelope stops refresh and retains the previous local cache instead of silently discarding data.

Replay rejects invalid names, missing/nonfolder or trashed parents, folder cycles, duplicate IDs, and normalized duplicate names within one folder. Folder trash hides its subtree; restore recovers it. Restore falls back to root when the previous parent is unavailable. Trash never deletes the physical content message, preserving copies and allowing recovery. Permanent deletion and physical garbage collection are not implemented in this version.

Mutation commits refresh before validation, send the immutable event, then refresh and verify that replay accepted it. Only accepted metadata publication permits an upload to be marked complete. Concurrent duplicate-name operations can reject a later event, leaving the file's physical content in the channel but not published in the virtual filesystem; the transfer then requires resolution/retry rather than reporting success.

## Local cache and recovery

Room caches the replayed virtual nodes and durable transfer checkpoints. It is not the authority. Reinstalling loses device-specific transfer queues and offline copies; completed remote content and folder metadata remain recoverable from the channel.

Recovery steps:

1. Use an authorized Telegram account that owns the channel.
2. Install and configure the same Abrgram filesystem version.
3. Authenticate normally, then let initialization load chat lists and channel history.
4. Verify folder and file counts and download known sample files, comparing SHA-256.
5. If refresh fails, preserve channel contents. Do not create another channel or delete suspected metadata messages to force recovery.

A full history scan is used on startup for a newly selected account/channel, explicit Refresh, and observed metadata edits or permanent deletions. Warm sync pages only newer confirmed server messages; an unchanged journal does not rewrite Room. Pending/failed messages are excluded. Telegram server message IDs are shifted by 20 bits, so older-page cursors preserve that encoding. No remote checkpoints are used. Multi-device runtime testing, retention checks, interrupted commit testing and large-history performance remain release gates.

## Security and integrity boundaries

Checksums detect accidental corruption, not a malicious account owner or attacker who controls the Telegram session. Cloud data is not client-side encrypted. Physical message deletion is not exposed. The app never claims that Telegram guarantees permanent storage. Keep independent backups of irreplaceable content.

Default root folders use stable canonical IDs and operation IDs, so concurrent setup remains idempotent. User renames, moves and trash are respected. New metadata retains its exact checksummed text; only Telegram formatting adds a collapsible JSON quotation.
