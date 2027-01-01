/**
 * Sparse drawable-priority allocation.
 *
 * Native fragment layers sort drawables by integer priority ascending
 * (VectorLayer) or by compensated descending insertion (ItemizedLayer).
 * Assigning priorities in sparse steps (seq * STEP) lets insertions and
 * removals update only the changed entries — a 3000-entry list with a new
 * entry at the front re-prioritizes exactly one entry instead of 3000.
 *
 * When the gap between neighbours is exhausted (adjacent ints), the whole
 * fragment is renumbered once — amortized O(1) per mutation.
 *
 * Compute and commit are separate steps: {@link #computeFor} is pure and
 * derives the changed set against the last COMMITTED state; {@link #commitFor}
 * persists a computation only after the native side applied it. A failed
 * native application therefore re-sends the same changes on the next
 * mutation instead of dropping them forever.
 */

const STEP = 1000;
// Renumber once priorities drift outside this safe band. Priorities are
// written to native as ints; without a floor/ceiling, repeated front/back
// insertions would grow the range unboundedly (int32 overflow after
// ~2^31/STEP leading inserts, and double precision loss far earlier).
const MIN_FLOOR = -(2 ** 30);
const MAX_CEILING = 2 ** 30;

export type PriorityComputation = {
	/** Complete entry→priority mapping for the fragment after applying. */
	next: Map<string, number>;
	/** Entries whose native priority must change (subset of `next`). */
	changed: Map<string, number>;
};

export class PriorityAllocator {
	private prioritiesByFragment = new Map<string, Map<string, number>>();

	/**
	 * Pure: computes the assignment for the given ordered entry list without
	 * storing anything. Kept entries in unchanged relative order keep their
	 * priority.
	 */
	computeFor(
		fragmentUuid: string,
		orderedEntryUids: string[]
	): PriorityComputation {
		const prev = this.prioritiesByFragment.get(fragmentUuid) ?? new Map();
		const next = new Map<string, number>();
		const changed = new Map<string, number>();

		if (orderedEntryUids.length === 0) {
			return { next, changed };
		}

		// Detect reordering of previously-known entries: if the subsequence
		// of kept entries is not strictly increasing in priority, every
		// priority is stale — renumber the whole fragment.
		let keptPrev = -Infinity;
		let needsRenumber = false;
		for (const uid of orderedEntryUids) {
			const p = prev.get(uid);
			if (p !== undefined) {
				if (p <= keptPrev) {
					needsRenumber = true;
					break;
				}
				keptPrev = p;
			}
		}

		if (needsRenumber) {
			orderedEntryUids.forEach((uid, i) => {
				const p = i * STEP;
				next.set(uid, p);
				if (prev.get(uid) !== p) {
					changed.set(uid, p);
				}
			});
			return { next, changed };
		}

		// First pass: kept entries keep their previous priority.
		for (const uid of orderedEntryUids) {
			const p = prev.get(uid);
			if (p !== undefined) {
				next.set(uid, p);
			}
		}

		// Second pass: assign new entries midpoints between neighbours.
		// `upperIndex` is the next entry that already has a priority. It only
		// moves forward, so the whole pass is linear.
		let upperIndex = 0;
		for (let i = 0; i < orderedEntryUids.length; i++) {
			const uid = orderedEntryUids[i]!;
			if (next.has(uid)) {
				continue;
			}

			// Everything before i is assigned, so the neighbour below is the
			// previous entry.
			const lower =
				i > 0 ? next.get(orderedEntryUids[i - 1]!) : undefined;
			if (upperIndex <= i) {
				upperIndex = i + 1;
				while (
					upperIndex < orderedEntryUids.length &&
					!next.has(orderedEntryUids[upperIndex]!)
				) {
					upperIndex++;
				}
			}
			const upper =
				upperIndex < orderedEntryUids.length
					? next.get(orderedEntryUids[upperIndex]!)
					: undefined;

			let p: number;
			if (lower === undefined && upper === undefined) {
				p = 0;
			} else if (lower === undefined) {
				p = upper! - STEP;
			} else if (upper === undefined) {
				p = lower + STEP;
			} else if (upper - lower > 1) {
				p = Math.floor((lower + upper) / 2);
			} else {
				// Gap exhausted — renumber the whole fragment once.
				return this.renumberAll(prev, orderedEntryUids);
			}

			// Guard against unbounded front/back drift — renumber once the
			// band is left instead of letting priorities grow without bound.
			if (p < MIN_FLOOR || p > MAX_CEILING) {
				return this.renumberAll(prev, orderedEntryUids);
			}

			next.set(uid, p);
			changed.set(uid, p);
		}

		return { next, changed };
	}

	/** Persists a computed assignment — call only after native success. */
	commitFor(fragmentUuid: string, next: Map<string, number>): void {
		this.prioritiesByFragment.set(fragmentUuid, next);
	}

	private renumberAll(
		prev: Map<string, number>,
		orderedEntryUids: string[]
	): PriorityComputation {
		const next = new Map<string, number>();
		const changed = new Map<string, number>();
		orderedEntryUids.forEach((uid, i) => {
			const p = i * STEP;
			next.set(uid, p);
			if (prev.get(uid) !== p) {
				changed.set(uid, p);
			}
		});
		return { next, changed };
	}

	/** Drops allocator state for a fragment that was destroyed. */
	forget(fragmentUuid: string): void {
		this.prioritiesByFragment.delete(fragmentUuid);
	}

	/**
	 * Drops ALL allocator state. Called on map teardown so a StrictMode re-arm
	 * re-applies priorities to freshly re-created fragments (whose uuids are
	 * identical across the double-mount — without this, `computeFor` sees an
	 * unchanged `changed` set and never re-sends `applyEntryPriorities`).
	 */
	reset(): void {
		this.prioritiesByFragment.clear();
	}
}
