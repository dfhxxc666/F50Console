
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const url = 'http://192.168.77.1:9090/ui/zashboard/#/proxies';
const origin = new URL(url).origin;
const src = fs.readFileSync(require('node:path').join(__dirname, '../app/src/main/java/dev/f50/console/PageFixes.kt'), 'utf8');
const js = src.split('fun panelViewportDiagnostics(')[1].split('"""')[1]
  .replace(/\x24\{JSONObject.quote\(url\)\}/, JSON.stringify(url));
const heightFix = src.split('fun restoreCollapsedPanelHeight(')[1].split('"""')[1];
const resources = [
  {name: origin+'/version', responseStatus: 200},
  {name: origin+'/proxies?token=never-include', responseStatus: 401},
  {name: origin+'/configs'},
  {name: origin+'/api/private?token=never-include', responseStatus: 403},
  {name: 'https://outside.invalid/proxies', responseStatus: 200},
];
const win = {};
win.top = win;
const panel = {getBoundingClientRect:()=>({height:690}), scrollHeight:730, childElementCount:1};
const state = {window:win, location:new URL(url), URL, innerWidth:393, innerHeight:711,
  visualViewport:{height:709.7}, document:{querySelector:()=>panel, getElementById:()=>null},
  getComputedStyle:()=>({display:'block', position:'static'}),
  performance:{getEntriesByType:(type)=>{assert.equal(type,'resource'); return resources;}}};
const report = vm.runInNewContext(js,state);
assert.equal(JSON.stringify(report), JSON.stringify({width:393,height:711,visualHeight:710,
  appHeight:690,appScrollHeight:730,responses:{'/version':200,'/proxies':401,'/configs':0},
  layout:{viewport:null,body:null,root:{display:'block',position:'static',height:690,scroll:730,children:1},content:null,fix:false,gestureInset:0,navigationBottom:0}}));
assert.equal(vm.runInNewContext(js,{...state,location:new URL(origin+'/ui/metacubexd/')}),null);
assert.equal(vm.runInNewContext(js,{...state,window:{top:{}}}),null);

for (const [panelUrl, selector] of [
  [url, '#app'], [origin + '/ui/metacubexd/#/overview', '#__nuxt'],
]) {
  let height = 0;
  let display = 'block';
  let style;
  let resize;
  let frame;
  let shifted = false;
  let offset;
  const hasZashboardDock = selector === '#app';
  const navigation = {
    getBoundingClientRect: () => ({height: 60, bottom: 705}),
    querySelector: link => /rules|connections/.test(link),
    style: {setProperty: (_, value) => { offset = value; }},
    setAttribute: () => { shifted = true; },
    removeAttribute: () => { shifted = false; },
  };
  const app = {
    childElementCount: 1,
    getBoundingClientRect: () => ({height}),
    querySelectorAll: () => [{parentElement: navigation}],
    querySelector: query => query === 'nav.tab-bar' && hasZashboardDock ? navigation : null,
  };
  navigation.parentElement = app;
  const layoutWindow = {
    addEventListener: (event, callback) => { assert.equal(event, 'resize'); resize = callback; },
    removeEventListener: (event, callback) => { assert.equal(event, 'resize'); assert.equal(callback, resize); resize = undefined; },
  };
  layoutWindow.top = layoutWindow;
  const layoutDocument = {
    getElementById: id => style?.id === id ? style : null,
    querySelector: actual => {
      assert.equal(actual, selector);
      return app;
    },
    createElement: () => ({remove: () => { style = undefined; }}),
    head: {append: next => { style = next; }},
  };
  const runHeightFix = (isSetup = false, gestureInset = 0) => vm.runInNewContext(
    heightFix.replace(/\x24\{JSONObject.quote\(url\)\}/, JSON.stringify(panelUrl))
      .replace(/\x24\{isSetup\}/, String(isSetup))
      .replace(/\x24\{gestureInsetPx\}/, String(gestureInset)),
    {...state, devicePixelRatio: 3, window: layoutWindow, document: layoutDocument,
      location: new URL(panelUrl), getComputedStyle: node => ({display, position: node === navigation ? 'fixed' : 'static'}),
      MutationObserver: class { observe() {} disconnect() {} },
      requestAnimationFrame: callback => { frame = callback; return 1; },
      cancelAnimationFrame: () => { frame = undefined; }},
  );
  runHeightFix();
  assert.match(style.textContent, /html, body,/);
  assert.ok(style.textContent.includes(`${selector} > div:first-child { height: 711px !important; }`));
  assert.equal(typeof resize, 'function');
  const firstStyle = style;
  runHeightFix();
  assert.equal(style, firstStyle);
  runHeightFix(true);
  assert.equal(style, undefined);
  assert.equal(resize, undefined);
  height = 711;
  runHeightFix();
  assert.equal(Boolean(style), hasZashboardDock);
  runHeightFix(true);
  runHeightFix(false, 60);
  assert.ok(style.textContent.includes(`${selector} > div:first-child { height: 711px !important; }`));
  frame();
  if (hasZashboardDock) {
    assert.match(style.textContent, /#app nav\.tab-bar.*\+ 8px\), 24px/);
    assert.equal(shifted, false);
  } else {
    assert.doesNotMatch(style.textContent, /nav\.tab-bar/);
    assert.equal(shifted, true);
    assert.equal(offset, '-14px');
  }
  runHeightFix(true);
  assert.equal(shifted, false);
  height = 0;
  display = 'contents';
  runHeightFix();
  assert.equal(style, undefined);
}

console.log('Panel diagnostics: geometry, same-origin HTTP status, sensitive-value exclusion and stale route checks passed.');
console.log('Collapsed panel recovery: both container selectors, setup cleanup and healthy layouts passed.');

