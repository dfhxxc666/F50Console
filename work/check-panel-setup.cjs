
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const source = fs.readFileSync(require('node:path').join(__dirname, '../app/src/main/java/dev/f50/console/PageFixes.kt'), 'utf8');
const url = 'http://192.168.77.1:9090/ui/zashboard/#/setup';
const fn = source.split('fun panelSetupLayout(')[1].split('"""')[1]
  .replace(/\x24\{JSONObject.quote\(url\)\}/, JSON.stringify(url));
const element = parentElement => ({parentElement, attrs: new Set(),
  setAttribute(name) {this.attrs.add(name);},
  hasAttribute(name) {return this.attrs.has(name);},
  removeAttribute(name) {this.attrs.delete(name);}
});
const root = element();
const body = element(root);
const app = element(body);
const card = element(app);
const input = {...element(card), getClientRects: () => [{}]};
let inputs = [];
let style, callback;
const context = {
  location: new URL(url),
  document: {documentElement: root, body, querySelectorAll: () => inputs,
    getElementById: id => style?.id === id ? style : null,
    createElement: () => element(),
    head: {append(node) {style = node;}}},
  getComputedStyle: () => ({visibility:'visible'}),
  MutationObserver: class { constructor(fn){ callback = fn; } observe(){} disconnect(){} },
  setTimeout() {},
};
const run = active => vm.runInNewContext(fn.replace(/\x24\{isSetup\}/,String(active)),context);
run(true);
assert.ok(root.hasAttribute('data-f50-panel-setup'));
assert.equal(card.hasAttribute('data-f50-panel-setup-container'),false);
inputs = [input];
callback();
assert.ok(card.hasAttribute('data-f50-panel-setup-container'));
assert.ok(app.hasAttribute('data-f50-panel-setup-container'));
assert.equal(body.hasAttribute('data-f50-panel-setup-container'),false);
assert.match(style.textContent,/overflow: visible !important/);
run(false);
assert.equal(root.hasAttribute('data-f50-panel-setup'),false);
console.log('Panel setup scrolling and route cleanup checks passed.');

