# Schematicannon recovery

[All guides](README.md) · [Project home](../README.md)

Paid schematicannon placement and detached refund delivery use a world-local,
checksummed transaction journal. Extraction starts only after its intent has
been durably admitted. The printer checks the target again before extraction.
If another builder has finished it, the cannon abandons the prepared payment
and advances without consuming stock. Placement and refunds retain transaction identities;
refund receipts also have individual identities. Journal writes are batched
off the server tick thread. A failed admission does not authorize extraction.

Minecraft saves chunks, inventories, block entities, dimension data and
entities separately. The journal does not make those stores atomic. After an
unclean shutdown, unresolved transactions are quarantined instead of
automatically replayed or refunded. The affected cannon origin remains blocked
until an operator reviews its actual persisted state. A clean, completed
server shutdown checkpoints the journal.

## Commands and permissions

Recovery inspection requires operator permission level 2; acknowledgement
requires level 4. Both lists accept an optional zero-based page (20 records per
page). The transaction journal is world-wide; escrow listing, inspection and
acknowledgement are scoped to the current dimension.

- `/createtiers recovery list [page]`
- `/createtiers recovery escrow [page]`
- `/createtiers recovery inspect <transaction>`
- `/createtiers recovery acknowledge <transaction> <fingerprint>`
- `/createtiers recovery inspect_escrow <entry>`
- `/createtiers recovery acknowledge_escrow <entry> <fingerprint>`

## Inspect an escrow entry

The escrow list prints a copyable entry UUID, parent transaction UUID and
`PENDING` or `QUARANTINED` before the bounded payload. Only quarantined entries
can be inspected or acknowledged. For example, copy the UUID printed after
`entry=` (not `parent=`) from `/createtiers recovery escrow 0`, run
`/createtiers recovery inspect_escrow <entry>`, and use its exact 64-character
dry-run fingerprint in `/createtiers recovery acknowledge_escrow <entry> <fingerprint>`
after manually reconciling that entry. A mismatch or insufficient permission
leaves the evidence untouched. Acknowledging the parent transaction is a
different, broader operation. Entry acknowledgements match the dimension,
entry UUID and exact evidence fingerprint across restarts. Changed evidence
or a legacy entry acknowledgement without a valid fingerprint requires fresh
inspection. If ownership changes during a refund, check the dispute snapshot
against the remaining receipts and delivered items before reconciling.

## Conflicting receipts

Live escrow claims that share a receipt ID are quarantined before payment.
The escrow list and inspection commands show the shared receipt ID, origin,
dimension and a short item summary before the full evidence preview. Check
both claims before acknowledging either one. Attached belt refunds check every
receipt against detached escrow in the same dimension. A collision blocks
both claims. Before spawning the first item, recovery decodes every unpaid
stack, including those beyond the current batch of 16. An unreadable stack
leaves the payment intact for inspection. A nonempty list of the wrong
element type is quarantined. A genuinely empty payment can complete.

The dimension saves unpaid receipt reservations across batches, denied
spawns and reloads. Each reservation records the parent transaction, origin
and receipt fingerprint. The cannon retains the items until delivery or
handoff to detached escrow. A competing claim blocks delivery even before
the cannon loads again. Resolving the competing escrow entry alone does
not clear the attached parent's reservation.

A retry or handoff must match the full set of outstanding reservations.
Only exact receipts already recorded as paid may appear in addition to that
set. Recovery skips those receipts without spawning another item. Loading
identical reservation rows keeps one copy. Divergent rows for the same
receipt and malformed rows appear as escrow conflicts with their original
data under `CreateTiersReservationEvidence`. Inspect each entry and the
affected parent transactions before acknowledging a conflict.

A completed entry can be suppressed automatically only when its dimension,
parent transaction, entry ID and original evidence match. The server retains
the most recent 4,096 completion fingerprints for the session. A completed ID
whose proof has expired requires operator review if it reappears.

## Before acknowledging a transaction

Acknowledgement records an explicit operator decision and never creates an
item refund. Back up the world, inspect the transaction and its evidence,
and reconcile the actual inventory, placed blocks, and retained receipts
before acknowledging. Legacy flights and retained receipts that predate write-ahead admission are
quarantined with stable, dimension-scoped identities. Unknown item data is
retained rather than decoded and discarded. Individual escrow conflicts expose
a dry-run fingerprint, so an operator can reconcile one entry without discarding
other receipts from the same paid shot. Acknowledgement is durable and audited,
and does not perform extraction, placement or refund. On startup, large journal
files are compacted through atomic replacement while retaining unresolved
evidence and acknowledgement tombstones. Completed flights and refund
entries release live payment records and futures after their last dependent
escrow retires; compact replay identities and the original durable journal
remain until a safe checkpoint.

## Journal integrity

New frames use CTJ2 framing with an independently checksummed header and
payload. Complete CTJ1 frames remain readable. A corrupt complete header or
payload, or an incomplete legacy frame whose length cannot be trusted, fails
closed without rewriting or truncating the original journal. Only a verified
incomplete CTJ2 trailing append can be discarded automatically. Do not delete
the journal to bypass recovery or downgrade a world containing CTJ2 frames;
back up the complete world and preserve the damaged file for recovery. A
checksum failure or unsuccessful journal write never authorizes extraction.

---

[Next guide · Pack-author quick start](getting-started.md)
