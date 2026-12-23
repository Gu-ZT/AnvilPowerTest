const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(process.argv[2]);
function read(name) {
    const lines = fs.readFileSync(path.join(root, name + '.csv'), 'utf8').trim().split(/\r?\n/);
    const fields = lines.shift().split(',');
    return lines.map(line => {
        const cols = line.split(',');
        if (cols.length !== fields.length) throw Error('Malformed ' + name + ' sample');
        return Object.fromEntries(fields.map((key, i) => [key, isNaN(+cols[i]) ? cols[i] : +cols[i]]));
    });
}
const stages = read('stages'), frames = read('frames'), ticks = read('ticks');
if (frames[0]?.view !== undefined) throw Error('Partial views are not acceptance data. Use visibility.cjs.');
if (frames[0]?.audit !== undefined) throw Error('Diagnostic windows are not acceptance data. Use audit.cjs.');
const fmt = x => Number(x.toFixed(4));
const mean = a => a.reduce((x, y) => x + y, 0) / a.length;
const p = (a, q) => a[Math.ceil(a.length * q) - 1];
const times = (samples, key) => samples.map(s => s[key] / 1e6).sort((a, b) => a - b);
if (!stages.length) throw Error('No complete stages');
const rows = stages.map(s => {
    const f = frames.filter(x => x.stage === s.stage);
    const warm = ticks.filter(x => x.stage === s.stage && x.end_ns <= s.start_ns);
    const t = ticks.filter(x => x.stage === s.stage && x.end_ns > s.start_ns && x.end_ns <= s.end_ns);
    if (f.length !== s.samples || !f.length || t.length < 2) throw Error('Incomplete stage ' + s.stage);
    const lines = ['links', 'full'].includes(s.display);
    const shell = ['shell', 'full'].includes(s.display);
    const edges = f.map(x => x.edges).sort((a,b) => a - b);
    const ages = f.map(x => x.age).sort((a,b) => a - b);
    // Earlier raw traces did not record subpasses; never infer their graphics mode from options.txt.
    const passes = s.oit === 'true' ? 3 : 0;
    const subpasses = f.map(x => x.oit_passes).sort((a,b) => a - b);
    const stageMatches = s.oit === undefined ? f.every(x => x.oit_passes === undefined) :
        ['true', 'false'].includes(s.oit) && f.every(x => x.oit_passes === passes);
    const checkViews = (shell || lines) && f[0].view_mismatches !== undefined;
    const views = checkViews ? f.reduce((n, x) => n + x.view_mismatches, 0) : '';
    const measured = s.placement !== undefined;
    const peaks = [s.slice_max_ns, s.setup_frame_ns, s.setup_tick_ns, s.setup_post_ns];
    // Minecraft's tick counter excludes Post work and time spent between ticks. Do not let a good P99 hide a long gap.
    const all = [...warm, ...t];
    const intervals = all.slice(1).map((x,i) => x.end_ns - all[i].end_ns);
    const post = Math.max(...intervals.slice(warm.length));
    // Include the gap crossing from warmup to the first sampled tick, even if the screenshot has already been taken.
    const warmPost = Math.max(0, ...intervals.slice(0, warm.length));
    const placementMatches = !measured || (['burst', 'staged'].includes(s.placement) && s.placement === stages[0].placement &&
        all.every((x,i) => !i || (x.server_tick === all[i-1].server_tick + 1 && intervals[i-1] > 0)) &&
        [s.wall_ns, s.setup_ns, s.host_ns].every(Number.isFinite) && Number.isInteger(s.slices) && s.slices >= 1 &&
        (s.placement !== 'burst' || (s.slices === 1 && s.wall_ns === s.setup_ns)) &&
        peaks.every(x => Number.isFinite(x) && x > 0) && s.wall_ns >= s.setup_ns && s.setup_ns >= s.slice_max_ns &&
        s.setup_ns >= s.host_ns && s.host_ns >= 0 && s.setup_ns <= s.slices * s.slice_max_ns);
    const valid = placementMatches && stageMatches && s.throttle === 'NONE' && t.every(x => x.moves === s.movers) && f.every(x =>
        (!checkViews || x.view_mismatches === 0) && x.tracked === s.n &&
        x.width === 1280 && x.height === 720 && x.iconified === 'false' &&
        x.visible === (s.display === 'off' ? 0 : s.n) && x.links === (lines ? s.n - (s.boxes || 0) : 0) &&
        x.surfaces === (shell ? s.n : 0) && (lines && s.n > 1 ? x.edges > 0 : x.edges === 0));
    const frame = times(f, 'frame_ns'), tick = times(t, 'tick_ns');
    const peak = t.reduce((a,b) => a.tick_ns >= b.tick_ns ? a : b);
    const seconds = (s.end_ns - s.start_ns) / 1e9;
    const fps = f.length / seconds, tps = (t.length - 1) * 1e9 / (t.at(-1).end_ns - t[0].end_ns);
    const steady = fps >= 60 && tps >= 19.95 && p(frame, .99) <= 33 && p(tick, .99) <= 50;
    const warmTick = Math.max(0, ...warm.map(x => x.tick_ns));
    const warmMove = Math.max(0, ...warm.map(x => x.move_ns));
    const hot = Math.max(s.first_frame_ns, s.warm_max_ns, s.detach_ns, s.attach_ns, warmTick) < 100e6;
    return {stage:s.stage, n:s.n, layers:s.layers, movers:s.movers, pitch:s.pitch, display:s.display, seconds:fmt(seconds),
        frames:f.length, fps:fmt(fps), frame_p95:fmt(p(frame,.95)), frame_p99:fmt(p(frame,.99)), frame_max:fmt(frame.at(-1)),
        extract_ms:fmt(mean(times(f,'extract_ns'))), ticks:t.length, tps:fmt(tps), mspt:fmt(mean(tick)),
        tick_p95:fmt(p(tick,.95)), tick_p99:fmt(p(tick,.99)), tick_max:fmt(tick.at(-1)), move_ms:fmt(mean(times(t,'move_ns'))),
        tick_over50:tick.filter(x => x > 50).length, tick_over100:tick.filter(x => x >= 100).length,
        peak_tick:peak.server_tick ?? '', peak_move_ms:peak.move_ns/1e6, move_max:fmt(times(t,'move_ns').at(-1)),
        edges_min:edges[0], edges_max:edges.at(-1), age_p99:p(ages,.99), age_max:ages.at(-1),
        initial_ms:s.initial_ns/1e6, first_frame_ms:s.first_frame_ns/1e6, setup_ms:s.setup_ns/1e6,
        host_ms:s.host_ns/1e6, commit_ms:(s.setup_ns - s.host_ns)/1e6, detach_ms:s.detach_ns/1e6, attach_ms:s.attach_ns/1e6,
        warm_max_ms:s.warm_max_ns/1e6, warm_tick_ms:warmTick/1e6, warm_move_ms:warmMove/1e6,
        links_ready_ms:s.links_ready_ns/1e6, boxes:s.boxes || 0, oit:s.oit ?? '',
        oit_passes_min:subpasses[0] ?? '',
        oit_passes_max:subpasses.at(-1) ?? '',
        view_mismatches:views, first_links:lines && s.n > 1 ? valid && s.links_ready_ns > 0 && s.links_ready_ns < 100e6 : '', valid,
        steady:valid && steady, hot_switch:s.attach_ns > 0 ? valid && hot : '',
        placement:s.placement ?? '', slices:s.slices ?? '', wall_ms:measured ? s.wall_ns/1e6 : '',
        slice_max_ms:measured ? s.slice_max_ns/1e6 : '', setup_frame_ms:measured ? s.setup_frame_ns/1e6 : '',
        setup_tick_ms:measured ? s.setup_tick_ns/1e6 : '', setup_post_ms:measured ? s.setup_post_ns/1e6 : '',
        no_setup_stall:measured ? valid && Math.max(...peaks) < 100e6 : '',
        warm_post_ms:measured && warm.length ? warmPost/1e6 : '',
        no_warm_stall:measured && warm.length ? valid && hot && warmPost < 100e6 : '',
        post_max_ms:measured ? post/1e6 : '',
        no_sample_stall:measured ? valid && post < 100e6 && frame.at(-1) < 100 && tick.at(-1) < 100 : ''};
});
const columns = Object.keys(rows[0]);
const write = (name, lines) => fs.writeFileSync(path.join(root, '..', name), lines.join('\n') + '\n');
write('game.csv', [columns.join(','), ...rows.map(x => Object.values(x).join(','))]);
write('report.md', ['# 电网压测（时间单位 ms）', '', columns.join(' | '), columns.map(() => '---').join('|'),
    ...rows.map(x => Object.values(x).join(' | '))]);
console.table(rows.map(({n,layers,movers,display,fps,frame_p99,tps,tick_p99,steady,valid}) =>
    ({n,layers,movers,display,fps,frame_p99,tps,tick_p99,steady,valid})));
if (rows.some(x => !x.valid)) throw Error('Incomplete tracking, motion or rendering. See raw samples.');
if (process.argv[3] === 'strict') {
    require('./continuity.cjs')(stages, rows, read('continuity'), frames, ticks);
} else if (process.argv[3]) {
    throw Error('Expected strict or no mode');
}
