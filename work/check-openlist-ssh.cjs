
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const src = fs.readFileSync(require('node:path').join(__dirname, '../app/src/main/java/dev/f50/console/PageFixes.kt'), 'utf8');
const url = 'http://192.168.77.1:5244/@manage';
const js = src.split('fun openListManageLayout(')[1].split('"""')[1]
  .replace(/\x24\{JSONObject.quote\(url\)\}/, JSON.stringify(url))
  .replace(/\x24\{documentScroll\}/, 'false');
const createRow = labels => {
  const markers = new Set();
  return {children: labels.map(textContent => ({textContent})), parentElement: {
    hasAttribute: name => markers.has(name), setAttribute: name => markers.add(name)
  }};
};
const profile = createRow(['名称', '指纹', '上次使用时间', '操作']);
const other = createRow(['名称', '分类', '上次使用时间', '操作']);
const lazy = createRow(['Title', 'Fingerprint', 'Last used time', 'Operation']);
let css, callback, titles = [other, profile], installed = 0;
const state = {
  location: new URL(url),
  document: {
    documentElement: {},
    getElementById: id => id === 'f50-openlist-manage-layout' ? css : null,
    createElement: () => ({}),
    querySelectorAll: selector => selector === '.title' ? titles : [],
    head: {append(style) { css = style; installed++; }}
  },
  MutationObserver: class { constructor(fn){ callback = fn; } observe(){} }
};
vm.runInNewContext(js,state);
assert.equal(profile.parentElement.hasAttribute('data-f50-ssh-keys'), true);
assert.equal(other.parentElement.hasAttribute('data-f50-ssh-keys'), false);
assert.match(css.textContent,/grid-template-columns:/);
assert.match(css.textContent,/overflow-x: auto/);
titles = [lazy];
callback();
assert.equal(lazy.parentElement.hasAttribute('data-f50-ssh-keys'), true);
vm.runInNewContext(js,state);
assert.equal(installed,1);
assert.match(css.textContent,/align-self: flex-start/);
console.log('OpenList SSH key layout checks passed.');

