// Validate the time span independently of the steady-state percentiles. Never silently accept stale or partial runs.
function verify(stages, rows, spans, frames, ticks) {
    if (stages.length !== 7 || spans.length !== 6 || rows.length !== stages.length || stages[0].n !== 0) {
        throw Error('Expected an empty scene followed by six full acceptance stages');
    }
    // Pre was added in phase 12. Only complete older exports may omit this clock.
    const hasPreTicks = ticks.some(t => 'pre_ns' in t);
    const hasPreSpans = spans.some(s => 'pre_max_ms' in s || 'peak_pre_tick' in s || 'long_pres' in s);
    if (hasPreTicks !== hasPreSpans) throw Error('partial Pre export');
    const hasPre = hasPreTicks;
    const failures = [];
    for (const [i,span] of spans.entries()) {
        const stage = i + 1, s = stages[stage], row = rows[stage], previous = spans[i-1];
        const error = message => { throw Error(`Stage ${stage}: ${message}`); };
        if (s.stage !== stage || span.stage !== stage || s.layers !== 1 + i % 2 || s.n !== 2048 || s.movers !== 512 ||
            s.pitch !== 8 || s.display !== 'full' || s.boxes !== 0 || s.oit !== 'false' || s.end_ns - s.start_ns < 64e9) {
            error('expected the full 64-second workload');
        }
        const first = span.from_tick, last = span.to_tick;
        if (!Number.isInteger(first) || !Number.isInteger(last) || first >= last ||
            !(span.start_ns < s.start_ns && span.end_ns >= s.end_ns) ||
            (previous && (previous.end_ns !== span.start_ns || previous.to_tick !== first))) {
            error('discontinuous or mismatched coverage');
        }
        const f = frames.filter(x => x.stage === stage), t = ticks.filter(x => x.stage === stage);
        if (!Number.isInteger(span.frames) || span.frames < f.length || !f.length || !t.length || row.view_mismatches !== 0 ||
            t[0].end_ns > s.start_ns || t.at(-1).end_ns < s.end_ns - 100e6 ||
            t[0].server_tick <= first || t.at(-1).server_tick > last || f.at(-1).end_ns !== s.end_ns ||
            f.some((x,j) => x.frame_ns <= 0 || x.end_ns - (j ? f[j-1].end_ns : s.start_ns) !== x.frame_ns) ||
            t.some(x => !(x.tick_ns > 0 && x.end_ns > span.start_ns && x.end_ns <= span.end_ns))) {
            error('raw samples outside the span or missing frames');
        }
        const peaks = [span.peak_tick,span.peak_post_tick];
        const clocks = [['frame',span.long_frames,span.frames],['tick',span.long_ticks,last-first],
            ['post',span.long_posts,last-first]];
        if (hasPre) {
            peaks.push(span.peak_pre_tick);
            clocks.push(['pre',span.long_pres,last-first]);
            let observed = 0;
            for (const [j,x] of t.entries()) {
                if (!(Number.isSafeInteger(x.pre_ns) && x.pre_ns > 0 && x.pre_ns <= x.end_ns)) error('invalid Pre clock');
                if (!j) continue;
                const gap = x.pre_ns - t[j-1].pre_ns;
                if (gap <= 0 || x.server_tick !== t[j-1].server_tick + 1) error('discontinuous Pre clock');
                if (gap / 1e6 > span.pre_max_ms) error('continuous Pre peak smaller than a raw sample');
                if (gap >= 100e6) observed++;
            }
            if (observed > span.long_pres) error('missing Pre stalls');
        }
        for (const peak of peaks) {
            if (!(Number.isInteger(peak) && first < peak && peak <= last)) error('invalid peak tick');
        }
        for (const [kind,count,total] of clocks) {
            const max = span[kind + '_max_ms'];
            if (!(Number.isFinite(max) && max > 0 && Number.isInteger(count) && count >= 0 && count <= total) ||
                (max >= 100) !== (count > 0)) error('inconsistent ' + kind + ' peak');
            if (count) failures.push(`stage ${stage}: ${count} ${kind} >= 100 ms (max ${max} ms)`);
        }
        if (span.frame_max_ms < Math.max(row.frame_max, row.first_frame_ms, row.warm_max_ms) ||
            span.tick_max_ms < Math.max(row.tick_max, row.warm_tick_ms, row.setup_tick_ms)) {
            error('continuous peak smaller than a raw sample');
        }
        for (const key of ['valid','steady','hot_switch','first_links','no_setup_stall','no_warm_stall','no_sample_stall']) {
            if (row[key] !== true) failures.push(`stage ${stage}: ${key}`);
        }
    }
    if (failures.length) throw Error('Acceptance failed:\n' + failures.join('\n'));
    console.log(`Complete coverage: ${spans.reduce((n,s) => n+s.frames, 0)} frames, ` +
        `${spans.at(-1).to_tick - spans[0].from_tick} consecutive ticks. All six stages passed.`);
}

module.exports = verify;
