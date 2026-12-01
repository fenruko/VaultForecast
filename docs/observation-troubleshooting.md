# Incomplete vault observations (26.3)

Version 1.0.1 captures an item stack as soon as it becomes available at entity
load or immediately after the client applies an entity-metadata packet. Previously
it was only read on the next client tick. A pickup/removal or merge processed
before that tick could destroy the original stack before it was copied.

The fallback metadata wait is now 40 client ticks instead of 10. Matching uses
the entity's original spawn tick and position, not the later metadata-resolution
tick. The event-expiry budget includes both the 20-tick ordering window and the
40-tick metadata window; the spatial and ordering checks are not relaxed.

The supplied log proves partial capture (two and three matched stacks followed
by an unmatched ejection), but does not identify which packet or server/mod
behavior caused the missing match. These changes address reproducible timing
races, not every possible cause of missing item entities.

## Trying the fix

1. Remove the old `vaultforecast-1.0.jar` and install `vaultforecast-1.0.1.jar`.
   Do not leave both jars in the mods folder, and do not install the sources jar.
2. Load your sequence as usual. Run `/vaultp forget` if old watches remain.
3. Watch an unopened ominous vault with `/vaultp watch` before using the key.
4. After inserting the key, stand a few blocks back, remain nearby, and let all
   items eject before collecting them. A client cannot recover an item's exact
   contents if the server never sends that item's data.
5. Once synchronization succeeds, compare `/vaultp get ominous 1` with the next
   observed opening before trusting `/vaultp find ominous heavy_core`.

A truly incomplete observation is still rejected. It is not made into an exact
forecast by assuming that the unobserved items match a generated sequence.

If it still fails, provide `logs/latest.log` from the new version. Useful lines:

- `No item data arrived for entity ...` — an entity loaded near a watch but its
  non-empty stack was not captured within the metadata budget.
- `A vault ejection ... produced no item entity ...` — no eligible stack could
  be matched to that event before the combined deadline.
- `Discarding ... N stack(s) collected for M ejection event(s)` — capture totals.

The regression suite covers immediate pickup/mutation, delayed metadata,
original-spawn-time correlation, deadline boundaries, duplicates, missing data,
dimension isolation, and loading the new client metadata hook through Fabric.
It is not a substitute for a live test on the affected multiplayer server.
