// Same-world diagnostics. Never accept these partial views as six-stage acceptance data.
const fs = require('node:fs');
const path = require('node:path');
const views = ['empty', 'panorama', 'oblique', 'wall', 'opening', 'restored'];
const modes = ['off', 'frustum', 'links', 'occlusion'];
const seconds = 3;
const windowNs = seconds * 1e9;
const fmt = x => +x.toFixed(4);
const sum = (a, key) => a.reduce((n, x) => n + x[key], 0);
const sorted = (a, key) => a.map(x => x[key] / 1e6).sort((a, b) => a - b);
const p = (a, q) => fmt(a[Math.ceil(q * a.length) - 1]);

function read(root, name) {
    const lines = fs.readFileSync(path.join(root, name + '.csv'), 'utf8').trim().split(/\r?\n/);
    const keys = lines.shift().split(',');
    return lines.map(line => {
        const cols = line.split(',');
        if (cols.length !== keys.length || cols.includes('')) throw Error('Malformed ' + name + ' row');
        return Object.fromEntries(keys.map((key, i) => [key, Number.isFinite(+cols[i]) ? +cols[i] : cols[i]]));
    });
}

function verifyFrame(f, stage, previous) {
    const window = Math.floor((previous - stage.start_ns) / windowNs);
    const index = Math.min(window, 2 * modes.length - 1 - window);
    const mode = modes[(stage.stage - 1 + index) % modes.length];
    const side = stage.stage === 2;
    const frustum = mode === 'off' ? 0 : stage.n - f.visible;
    const rejected = f.culling_occlusion_rejected;
    if (window < 0 || window >= 2 * modes.length || f.window !== window || f.culling_mode !== mode ||
        f.view !== views[stage.stage] || f.end_ns - previous !== f.frame_ns || !(f.frame_ns > 0) ||
        f.width !== 1280 || f.height !== 720 || f.iconified !== 'false' || f.pitch_deg !== (side ? 46 : 90) ||
        f.stone_center !== String(stage.stage === 3) || f.stone_side !== String([3, 4].includes(stage.stage)) ||
        f.tracked !== stage.n || f.culling_candidates !== stage.n || f.view_mismatches !== 0 || f.oit_passes !== 0 ||
        (side ? !(f.visible > 0 && f.visible < stage.n) : f.visible !== stage.n) ||
        (side ? !(f.links > 0 && f.links <= f.visible) : f.links !== stage.n - stage.boxes) ||
        f.culling_frustum_rejected !== frustum || f.culling_visible !== stage.n - frustum - rejected ||
        f.surfaces !== f.culling_visible || f.surfaces < 0 || rejected < 0 ||
        (mode !== 'occlusion' && (rejected !== 0 || f.culling_occlusion_tests !== 0)) ||
        (mode === 'occlusion' && f.culling_occlusion_tests !== ([3, 4].includes(stage.stage) ? f.visible : 0)) ||
        (mode === 'occlusion' && stage.stage === 3 && rejected !== stage.n) ||
        (mode === 'occlusion' && stage.stage === 4 && !(rejected > 0 && rejected < stage.n)) ||
        (![3, 4].includes(stage.stage) && rejected !== 0) || !(f.edge_candidates > 0 && f.edges > 0) ||
        (mode === 'links' && side ? f.edges >= f.edge_candidates : f.edges !== f.edge_candidates) ||
        ![f.submit_ns, f.extract_ns].every(x => Number.isFinite(x) && x > 0)) {
        throw Error(`Invalid ${views[stage.stage]} frame at ${f.end_ns}, expected ${mode} window ${window}`);
    }
}

function summarize(stage, mode, frames, ticks) {
    const times = sorted(frames, 'frame_ns');
    const tickTimes = sorted(ticks, 'tick_ns');
    const duration = sum(frames, 'frame_ns');
    const avg = (key, scale = 1) => fmt(sum(frames, key) / frames.length / scale);
    return {view:views[stage.stage], mode, frames:frames.length, seconds:fmt(duration / 1e9), fps:fmt(frames.length * 1e9 / duration),
        p95_ms:p(times, .95), p99_ms:p(times, .99), max_ms:p(times, 1), frames_ge100:times.filter(x => x >= 100).length,
        extract_ms:avg('extract_ns', 1e6), submit_ms:avg('submit_ns', 1e6), ranges:avg('surfaces'),
        frustum_rejected:avg('culling_frustum_rejected'), tests:avg('culling_occlusion_tests'), occluded:avg('culling_occlusion_rejected'),
        candidates:avg('edge_candidates'), edges:avg('edges'), ticks:ticks.length, tps:fmt(ticks.length * 1e9 / sum(ticks, 'post_ns')),
        tick_p99_ms:p(tickTimes, .99), tick_max_ms:p(tickTimes, 1), ticks_ge100:tickTimes.filter(x => x >= 100).length,
        post_max_ms:p(sorted(ticks, 'post_ns'), 1), posts_ge100:ticks.filter(t => t.post_ns >= 1e8).length,
        first_links_ms:fmt(stage.links_ready_ns / 1e6), warm_max_ms:fmt(stage.warm_max_ns / 1e6)};
}

function report(stages, frames, ticks) {
    if (stages.length !== views.length || stages[0].n !== 0) throw Error('Expected visibility suite');
    const rows = [];
    for (let id = 1; id < views.length; id++) {
        const stage = stages[id];
        const sample = frames.filter(f => f.stage === id);
        const server = ticks.filter(t => t.stage === id);
        if (stage.stage !== id || stage.n !== 2048 || stage.movers !== 512 || stage.boxes !== 64 || stage.layers !== 1 ||
            stage.display !== 'full' || stage.pitch !== 8 || stage.throttle !== 'NONE' || stage.oit !== 'false' ||
            stage.end_ns - stage.start_ns < 2 * modes.length * windowNs || sample.length !== stage.samples ||
            !(stage.links_ready_ns > 0 && stage.warm_max_ns > 0)) throw Error(`Unexpected stage ${id}`);
        let previous = stage.start_ns;
        for (const f of sample) {
            verifyFrame(f, stage, previous);
            previous = f.end_ns;
        }
        if (previous !== stage.end_ns || !server.length || server[0].end_ns > stage.start_ns) throw Error('Clock mismatch');
        const motion = [];
        for (let i = 1; i < server.length; i++) {
            const t = server[i], last = server[i - 1];
            if (t.end_ns <= stage.start_ns || t.end_ns > stage.end_ns) continue;
            if (t.server_tick !== last.server_tick + 1 || t.moves !== stage.movers || !(t.tick_ns > 0 && t.end_ns > last.end_ns)) {
                throw Error(`Discontinuous tick or missing motion in stage ${id}`);
            }
            motion.push({...t, post_ns:t.end_ns - last.end_ns});
        }
        for (let window = 0; window < 2 * modes.length; window++) {
            const part = sample.filter(f => f.window === window);
            if (!part.length) throw Error(`Missing window ${window}`);
            const first = part[0].end_ns - part[0].frame_ns, end = part.at(-1).end_ns;
            const slice = motion.filter(t => t.end_ns > first && t.end_ns <= end);
            if (slice.length < 2) throw Error(`Missing ticks in window ${window}`);
            for (const t of slice) t.mode = part[0].culling_mode;
        }
        for (const mode of modes) {
            rows.push(summarize(stage, mode, sample.filter(f => f.culling_mode === mode), motion.filter(t => t.mode === mode)));
        }
    }
    return rows;
}

module.exports = report;
if (require.main === module) {
    const root = path.resolve(process.argv[2]);
    const rows = report(read(root, 'stages'), read(root, 'frames'), read(root, 'ticks'));
    const lines = [Object.keys(rows[0]).join(','), ...rows.map(r => Object.values(r).join(','))];
    fs.writeFileSync(path.join(root, '..', 'visibility.csv'), lines.join('\n') + '\n');
    console.table(rows);
}
