
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const content = fs.readFileSync(require('node:path').join(__dirname, '../app/src/main/java/dev/f50/console/PageFixes.kt'),'utf8');
const manage = 'http://192.168.77.1:5244/@manage';
const panel = 'http://192.168.77.1:9090/ui/zashboard/';
const run = (name, url, state, documentScroll) => vm.runInNewContext(content.split('fun '+name+'(')[1].split('"""')[1]
  .replace(/\x24\{JSONObject.quote\(url\)\}/, JSON.stringify(url))
  .replace(/\x24\{documentScroll\}/, String(documentScroll)),
  {location: new URL(url), ...state});
function fixture() {
  const element = (children = []) => ({
    children, lastElementChild: children.at(-1), attrs: {},
    setAttribute(name, value) { this.attrs[name] = value; }
  });
  const root = element();
  const content = element();
  const workspace = element([element(), content]);
  let style;
  const state = {
    document: {documentElement: root,
      querySelector: () => ({nextElementSibling: workspace}),
      querySelectorAll: () => [],
      getElementById: id => id.startsWith('f50') ? style : root,
      createElement: () => element(),
      head: {append(sheet) { style = sheet; }}},
    MutationObserver: class {observe() {}}
  };
  return {state, root, workspace, content, style: () => style};
}
const open = fixture();
run('openListManageLayout', manage, open.state, true);
assert.ok('data-f50-openlist-document-scroll' in open.root.attrs);
assert.ok('data-f50-openlist-workspace' in open.workspace.attrs);
assert.ok('data-f50-openlist-content' in open.content.attrs);
assert.match(open.style().textContent, /overflow: visible !important/);
assert.match(open.style().textContent, /\[role="dialog"\]:has\(a\[href\^="\/@manage"\]\)\s*\{\s*position: fixed !important;\s*top: 0 !important;\s*bottom: 0 !important;/);
assert.match(open.style().textContent, /header:has\(button\[aria-label="menu"\]\):has\(button\[aria-label="logout"\]\)/);
const stable = fixture();
run('openListManageLayout', manage, stable.state, false);
assert.deepEqual(stable.workspace.attrs, {});
const tf = fixture();
run('openListManageLayout', 'http://192.168.77.1:5244/F50', tf.state, true);
assert.equal(tf.style(), undefined);
const viewport = {content: 'width=device-width, viewport-fit=contain, initial-scale=1'};
const panelState = {document:{querySelector: () => viewport}};
run('panelEdgeToEdgeLayout', panel, panelState);
assert.equal(viewport.content, 'width=device-width, initial-scale=1, viewport-fit=cover');
run('panelEdgeToEdgeLayout', panel, panelState);
assert.equal(viewport.content, 'width=device-width, initial-scale=1, viewport-fit=cover');
console.log('OpenList document scrolling and panel viewport checks passed.');

