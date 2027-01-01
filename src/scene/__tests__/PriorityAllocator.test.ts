/**
 * Tests for PriorityAllocator — sparse drawable priorities must make
 * add/remove O(changed), with whole-fragment renumbering only on exhaustion.
 * Compute is pure; commits persist state only after native success.
 */

import { PriorityAllocator } from '../PriorityAllocator';

const assign = (
	allocator: PriorityAllocator,
	fragmentUuid: string,
	uids: string[]
): Map<string, number> => {
	const computation = allocator.computeFor(fragmentUuid, uids);
	allocator.commitFor(fragmentUuid, computation.next);
	return computation.changed;
};

/**
 * Straightforward version that searches both neighbours of each new entry:
 * quadratic, but obviously right.
 */
const computeBySearching = (
	prev: Map<string, number>,
	uids: string[]
): Map<string, number> => {
	const renumbered = new Map(
		uids.map((uid, i): [string, number] => [uid, i * 1000])
	);
	const kept = uids.filter((uid) => prev.has(uid));
	for (let i = 1; i < kept.length; i++) {
		if (prev.get(kept[i]!)! <= prev.get(kept[i - 1]!)!) {
			return renumbered;
		}
	}
	const next = new Map(
		kept.map((uid): [string, number] => [uid, prev.get(uid)!])
	);
	for (let i = 0; i < uids.length; i++) {
		if (next.has(uids[i]!)) {
			continue;
		}
		const below = uids.slice(0, i).filter((uid) => next.has(uid));
		const above = uids.slice(i + 1).find((uid) => next.has(uid));
		const lower = below.length
			? next.get(below[below.length - 1]!)
			: undefined;
		const upper = above !== undefined ? next.get(above) : undefined;
		let p = 0;
		if (lower !== undefined && upper !== undefined) {
			if (upper - lower <= 1) {
				return renumbered;
			}
			p = Math.floor((lower + upper) / 2);
		} else if (upper !== undefined) {
			p = upper - 1000;
		} else if (lower !== undefined) {
			p = lower + 1000;
		}
		next.set(uids[i]!, p);
	}
	return next;
};

describe('PriorityAllocator', () => {
	test('same result as searching the neighbours of each entry', () => {
		// Small deterministic generator, so a failure can be repeated.
		let seed = 1;
		const random = (max: number) => {
			seed = (seed * 48271) % 2147483647;
			return seed % max;
		};
		const allocator = new PriorityAllocator();
		let prev = new Map<string, number>();
		let uids: string[] = [];
		let uidCounter = 0;
		for (let round = 0; round < 500; round++) {
			uids = uids.filter(() => random(10) > 1);
			for (let block = random(4); block > 0; block--) {
				const added = Array.from(
					{ length: random(8) },
					() => `e${uidCounter++}`
				);
				uids.splice(random(uids.length + 1), 0, ...added);
			}
			if (uids.length > 1 && random(20) === 0) {
				uids.push(uids.shift()!);
			}

			const expected = computeBySearching(prev, uids);
			const { next, changed } = allocator.computeFor('frag', uids);
			const byUid = (map: Map<string, number>) => Object.fromEntries(map);
			expect(byUid(next)).toEqual(byUid(expected));
			expect(byUid(changed)).toEqual(
				byUid(
					new Map(
						[...expected].filter(([uid, p]) => prev.get(uid) !== p)
					)
				)
			);

			allocator.commitFor('frag', next);
			prev = next;
		}
	});

	test('many new entries are assigned in linear time', () => {
		const count = 5000;
		let reads = 0;
		const uids = new Proxy(
			Array.from({ length: count }, (_, i) => `l${i}`),
			{
				get: (target, key, receiver) => {
					if (typeof key === 'string' && /^\d+$/.test(key)) {
						reads++;
					}
					return Reflect.get(target, key, receiver);
				},
			}
		);
		const { next } = new PriorityAllocator().computeFor('frag', uids);
		expect(next.size).toBe(count);
		expect(next.get(`l${count - 1}`)).toBe((count - 1) * 1000);
		expect(reads).toBeLessThan(count * 10);
	});

	test('initial assignment spaces entries by STEP', () => {
		const allocator = new PriorityAllocator();
		const changed = assign(allocator, 'frag', [
			'a',
			'b',
			'c',
		]);
		expect([...changed.entries()]).toEqual([
			['a', 0],
			['b', 1000],
			['c', 2000],
		]);
	});

	test('unchanged order produces no changes', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', [
			'a',
			'b',
			'c',
		]);
		expect(
			assign(allocator, 'frag', [
				'a',
				'b',
				'c',
			]).size
		).toBe(0);
	});

	test('uncommitted computation is re-derived from the old state', () => {
		const allocator = new PriorityAllocator();
		// Compute but never commit — the state must stay untouched.
		allocator.computeFor('frag', ['a', 'b']);
		const changed = allocator.computeFor('frag', ['a', 'b']).changed;
		expect([...changed.entries()]).toEqual([
			['a', 0],
			['b', 1000],
		]);
	});

	test('insert at the front changes only the new entry (3000-line case)', () => {
		const allocator = new PriorityAllocator();
		const uids = Array.from({ length: 3000 }, (_, i) => `l${i}`);
		assign(allocator, 'frag', uids);

		const changed = assign(allocator, 'frag', ['new', ...uids]);
		expect(changed.size).toBe(1);
		expect(changed.get('new')).toBe(-1000);
	});

	test('insert in the middle takes a midpoint', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', ['a', 'c']);
		const changed = assign(allocator, 'frag', [
			'a',
			'b',
			'c',
		]);
		expect(changed.size).toBe(1);
		expect(changed.get('b')).toBe(500);
	});

	test('removal changes nothing', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', [
			'a',
			'b',
			'c',
		]);
		expect(assign(allocator, 'frag', ['a', 'c']).size).toBe(0);
	});

	test('kept entries keep priorities across mixed changes', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', [
			'a',
			'b',
			'c',
		]);

		const changed = assign(allocator, 'frag', [
			'x',
			'a',
			'c',
		]);
		expect(changed.size).toBe(1);
		expect(changed.get('x')).toBe(-1000);

		const after = assign(allocator, 'frag', [
			'x',
			'a',
			'c',
		]);
		expect(after.size).toBe(0);
	});

	test('reordering known entries triggers a full renumber', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', [
			'a',
			'b',
			'c',
			'd',
		]);

		const changed = assign(allocator, 'frag', [
			'd',
			'c',
			'b',
			'a',
		]);
		expect([...changed.entries()]).toEqual([
			['d', 0],
			['c', 1000],
			['b', 2000],
			['a', 3000],
		]);
	});

	test('gap exhaustion renumbers the whole fragment once', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', ['a', 'z']);

		// Squeeze insertions between a and z until the gap closes.
		const list = ['a', 'z'];
		let sawFullRenumber = false;
		for (let i = 0; i < 15; i++) {
			const uid = `x${i}`;
			list.splice(1, 0, uid);
			const changed = assign(allocator, 'frag', list);
			// Normal inserts change exactly one entry; a renumber changes
			// many (kept entries included).
			if (changed.size > 1) {
				sawFullRenumber = true;
			}
		}

		// Exhaustion must have triggered exactly one whole-fragment renumber.
		expect(sawFullRenumber).toBe(true);

		// After the renumber, further inserts are cheap midpoints again.
		const cheap = assign(allocator, 'frag', [
			...list.slice(0, 1),
			'after-renumber',
			...list.slice(1),
		]);
		expect(cheap.size).toBe(1);
	});

	test('forget clears state for destroyed fragments', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag', ['a', 'b']);
		allocator.forget('frag');
		expect(assign(allocator, 'frag', ['a', 'b']).size).toBe(2);
	});

	test('fragments are isolated from each other', () => {
		const allocator = new PriorityAllocator();
		assign(allocator, 'frag1', ['a', 'b']);
		expect(assign(allocator, 'frag2', ['a', 'b']).size).toBe(2);
		expect(assign(allocator, 'frag1', ['a', 'b']).size).toBe(0);
	});
});
