'use strict';
// Exercise the JS actually injected by MainActivity, including the scroll/resize handlers.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const source = fs.readFileSync(path.join(__dirname, '../app/java/com/phoneinspect/MainActivity.java'), 'utf8');
const declaration = source.match(/private static final String JS =([\s\S]*?)";/)[1] + '"';
const script = declaration.match(/"(?:[^"\\]|\\.)*"/g).map(s => JSON.parse(s)).join('');
const window = new EventTarget();
const document = new EventTarget();
const overlays = new Set();
let top = 15, picks = 0;
const target = {
    tagName: 'BUTTON', id: 'pick-me', nodeType: 1, isConnected: true,
    getBoundingClientRect: () => ({left: 10, top, width: 80, height: 30})
};
document.head = {appendChild() {}};
document.documentElement = {style: {}, appendChild: node => overlays.add(node)};
document.createElement = () => ({style: {}, remove() { overlays.delete(this); }});
document.elementFromPoint = () => target;
vm.runInNewContext(script, {window, document, getComputedStyle: () => ({}),
    PI: {element(json) { assert.equal(JSON.parse(json).id, target.id); picks++; }}});
function tap() {
    const points = [{clientX: 20, clientY: 20}];
    for (const e of ['touchstart', 'touchend']) {
        document.dispatchEvent(Object.assign(new Event(e), {touches: points, changedTouches: points}));
    }
}
function resizeAndScroll() {
    for (const e of ['resize', 'resize', 'scroll']) window.dispatchEvent(new Event(e));
}
function visible() {
    return [...overlays].filter(o => o.style.display === 'block').length;
}
window.__PI_SETPICK(true);
tap();
assert.equal(visible(), 1);
top = 35;
resizeAndScroll();
assert.equal([...overlays][0].style.top, '35px');
window.__PI_SETPICK(false);
assert.equal(visible(), 0);
resizeAndScroll();
assert.equal(visible(), 0, 'resize or scroll revived the previous selection');
assert.equal(overlays.size, 0, 'overlay leaked into DOM');
tap();
assert.equal(picks, 1);
window.__PI_SETPICK(true);
resizeAndScroll();
assert.equal(visible(), 0, 'new session must start empty');
tap();
assert.equal(picks, 2);
assert.equal(visible(), 1);
target.isConnected = false;
resizeAndScroll();
assert.equal(overlays.size, 0);
target.isConnected = true;
tap();
assert.equal(visible(), 1);
window.dispatchEvent(new Event('pagehide'));
assert.equal(window.__PI_PICK, false);
assert.equal(overlays.size, 0);
window.__PI_SETPICK(false);
window.__PI_SETPICK(false);
resizeAndScroll();
assert.equal(overlays.size, 0);
console.log('PASS: picker follows, stops, stays removed and restarts cleanly');
