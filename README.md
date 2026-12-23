# QUIK (Fork)

A fork of [octoshrimpy/quik](https://github.com/octoshrimpy/quik) (`v4.3.7`+, itself a continuation of [QKSMS](https://github.com/moezbhatti/qksms)) with Trash & inline message deletion, smarter message scheduling, upgraded spam/content filtering, and safer SMS deduplication/backups.

---

## Highlights Over Base QUIK

- **Trash Folder & Multi-Select Inline Message Deletion:** Conversation-level Trash folder with immediate move-to-Trash + Undo, Restore, Empty trash, auto-restore with full history when new messages arrive, 30-day automatic expiry, and multi-select permanent deletion of individual inline messages/attachments inside conversations.
- **Inline Scheduled Messages & Quick Presets:** Long-press Send to schedule messages with smart presets (*Later today*, *Later tonight*, *Tomorrow*) or custom date/time, and view/edit/send/delete scheduled messages inline inside conversations.
- **Upgraded Content Filtering & Blocked Conversations UX:** Route content-filtered messages to *Blocked messages* (instead of silently dropping when *Drop messages* is off), import/export filter rules as JSON or from an external URL, view an unread blocked-messages banner on the Home screen, and see the exact matched phrase & filter rule (with tap-to-copy) inside blocked conversations.
- **Safe Deduplication & Idempotent Restore:** Timestamp-aware SMS deduplication that preserves identical replies across different days without touching MMS attachments, plus duplicate-skipping during Backup Restore.
- **Cleaner UI:** Removed the *"Enjoying QUIK?"* rating/star banner from the navigation drawer and fixed overlapping FAB/dialog layouts in Blocking screens.

---

## Changelog (Since Base QUIK `v4.3.7`)

### v4.3.18
- **Added:** Support user-configured left/right swipe actions in *Blocked messages*, and add *Select all* alongside *Unblock* and *Delete permanently* in multi-select mode.
- **Added:** Tap any existing rule in *Message content filters* to open and edit it in place.
- **Added:** Add *Import Spam Rules* to the 3-dots menu in *Message content filters* to load the repo's default spam ruleset with deduplication so repeated imports keep only one copy of each rule.
- **Fixed:** Fix *Blocked messages* multi-select toolbar icons being invisible (untinted white-on-white) in Light theme.
- **Fixed:** Fix opened blocked conversations remaining bold as unread after backing out to *Blocked messages*.

### v4.3.17
- **Fixed:** Fixed the Home screen unread blocked-messages bottom banner failing to appear on cold launch or resume when unread blocked messages are waiting in *Blocked messages*.
- **Fixed:** Fixed tapping links inside message bubbles (both blocked and normal conversations) failing to open or prompt for external links.

### v4.3.16
- **Added:** Trash folder in the navigation drawer with immediate move-to-Trash + Undo, Restore, Empty trash, auto-restore with full history on new incoming/outgoing messages, and 30-day automatic permanent deletion.
- **Added:** Multi-select deletion of individual inline messages and attachments inside a conversation by long-pressing any bubble and tapping additional messages (permanently deletes selected messages without moving them to Trash).

### v4.3.15
- **Added:** Top banner inside blocked conversations displaying the exact matched phrase and full filter rule (regex or keyword) with tap-to-copy.

### v4.3.14
- **Removed:** Removed the *"Enjoying QUIK?"* rating banner and session-tracking code from the navigation drawer.

### v4.3.13
- **Fixed:** Fixed crash when opening conversations caused by attaching Realm change listeners to frozen scheduled message collections.
- **Chore:** Added Google Maven Central mirror and cleaned up Gradle repository ordering for reliable CI builds.

### v4.3.12
- **Fixed:** Placed *Cancel* and *Create* buttons inside the *"Block messages matching"* section above the external source divider.
- **Fixed:** Added bottom list padding in *Message content filters* and *Blocked numbers* so the `+` button never overlaps the `x` delete buttons.

### v4.3.11
- **Added:** Long-press the Send button to schedule messages with quick presets (*Later today*, *Later tonight*, *Tomorrow*) or a custom date and time.
- **Added:** Display scheduled messages inline inside conversations with tap options to edit, send now, copy, or delete.

### v4.3.10
- **Changed:** Moved external filter rule URL loading into the `+` Create Filter dialog (*"Load rules from external source"*) and removed the hardcoded GitHub URL from the 3-dots menu.

### v4.3.9
- **Fixed:** Made SMS deduplication compare actual sent/received timestamps so identical replies on different days are preserved and MMS attachments remain untouched.
- **Fixed:** Refreshed conversation previews immediately after removing duplicate messages.
- **Fixed:** Skipped already-existing SMS rows during Backup Restore so restores never create duplicate messages.
- **Changed:** Updated *About QUIK* GitHub, Changelog, and Contact links.

### v4.3.8
- **Added:** Routed content-filtered messages to *Blocked messages* when *Drop messages* is turned off.
- **Added:** JSON import/export and external ruleset loading for message content filters.
- **Added:** Home screen unread blocked-messages banner with direct *View* navigation and auto-mark-read.
- **Fixed:** Fixed first-time sender blocking, regex substring/multiline matching, and blocked reason/snippet visibility.

---

## License

QUIK is released under **The GNU General Public License v3.0 (GPLv3)** — see [LICENSE](LICENSE) for details.

