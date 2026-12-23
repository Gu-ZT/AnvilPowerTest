const fs = require('node:fs');
const path = require('node:path');

module.exports = function read(root, name) {
    const lines = fs.readFileSync(path.join(root, name + '.csv'), 'utf8').trim().split(/\r?\n/);
    const keys = lines.shift().split(',');
    return lines.map(line => {
        const cols = line.split(',');
        if (cols.length !== keys.length || cols.includes('')) throw Error('Malformed ' + name + ' row');
        return Object.fromEntries(keys.map((key, i) => [key, Number.isFinite(+cols[i]) ? +cols[i] : cols[i]]));
    });
};
