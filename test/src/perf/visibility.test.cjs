const assert = require('node:assert/strict');
const {test} = require('node:test');
const report = require('./visibility.cjs');

// Synthetic clocks for the verifier, never used as benchmark data.
function fixture() {
    const stages = [{n:0}], frames = [], ticks = [];
    const modes = ['off', 'frustum', 'links', 'occlusion'];
    for (const [i, view] of ['panorama', 'oblique', 'wall', 'opening', 'restored'].entries()) {
        const stage = i + 1, start = stage * 30e9, side = stage === 2;
        stages.push({stage, n:2048, movers:512, boxes:64, layers:1, display:'full', pitch:8, throttle:'NONE', oit:'false',
            samples:240, links_ready_ns:120e6, warm_max_ns:80e6, start_ns:start, end_ns:start + 24e9});
        for (let j = 0; j < 240; j++) {
            const window = Math.floor(j / 30), mode = modes[(i + Math.min(window, 7 - window)) % modes.length];
            const rejected = side && mode !== 'off' ? 1088 : 0;
            const tested = mode === 'occlusion' && [3, 4].includes(stage);
            let hidden = 0;
            if (tested) hidden = stage === 3 ? 2048 : 1024;
            frames.push({stage, view, window, end_ns:start + (j + 1) * 1e8, frame_ns:1e8, width:1280, height:720,
                iconified:'false', pitch_deg:side ? 46 : 90, stone_center:String(stage === 3), stone_side:String(stage === 3 || stage === 4),
                tracked:2048, links:side ? 930 : 1984, visible:side ? 960 : 2048, culling_mode:mode, culling_candidates:2048, culling_frustum_rejected:rejected,
                culling_occlusion_tests:tested ? 2048 : 0, culling_occlusion_rejected:hidden, culling_visible:2048 - rejected - hidden,
                surfaces:2048 - rejected - hidden, edges:side && mode === 'links' ? 2090 : 5953, edge_candidates:5953, view_mismatches:0,
                oit_passes:0, submit_ns:4e6, extract_ns:1e6});
        }
        for (let j = 0; j <= 480; j++) ticks.push({stage, server_tick:j, end_ns:start + j * 5e7, moves:512, tick_ns:1e7});
    }
    return [stages, frames, ticks];
}

test('paired windows preserve slow frames, topology latency and tick counts', () => {
    const rows = report(...fixture());
    assert.equal(rows.length, 20);
    assert.ok(rows.every(r => r.frames_ge100 === 60 && r.first_links_ms === 120 && r.ticks === 120 && r.tps === 20));
    assert.equal(rows.find(r => r.view === 'oblique' && r.mode === 'links').edges, 2090);
});

test('reject missing work, absent wall, incorrect visibility, and frame or tick gaps', () => {
    for (const change of [f => f[0].surfaces--, f => f[0].view_mismatches++, f => f[480].stone_center = 'false',
        f => f[240].visible = 2048, f => f[15].end_ns++, f => f[0].edge_candidates--, f => f[0].window++]) {
        const data = fixture();
        change(data[1]);
        assert.throws(() => report(...data), /Invalid/);
    }
    const data = fixture();
    data[2][23].moves--;
    assert.throws(() => report(...data), /motion/);
    data[2].splice(23, 1);
    assert.throws(() => report(...data), /Discontinuous/);
});
