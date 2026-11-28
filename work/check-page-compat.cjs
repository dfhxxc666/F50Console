const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const file = fs.readFileSync(require('node:path').join(__dirname, '../app/src/main/java/dev/f50/console/PageFixes.kt'), 'utf8');
const script = name => file.split('fun ' + name + '(')[1].split('"""')[1];
const layout = script('openListLoginLayout');
const panel = script('fillPanelAddress');
const nav = script('navigationBackgroundScript');
const run = (script, url, context) => vm.runInNewContext(
  script.replace(/\x24\{JSONObject.quote\(url\)\}/, JSON.stringify(url)), context);
const login = 'http://192.168.77.1:5244/@login?redirect=%2FF50';
const tfUrl = 'http://192.168.77.1:5244/F50';
let clicks = 0;
let observed = false;
const announcement = {
  textContent: 'Welcome to the OpenList project! For updates, please visit our project repository.',
  style: { setProperty: (name, value) => { assert.equal(name, 'display'); assert.equal(value, 'none'); } },
  querySelectorAll: () => [{getAttribute: () => 'Close', click: () => { clicks++; }}]
};
const dismissal = {
  location: new URL(tfUrl),
  document: {body: {}, documentElement: {}, querySelectorAll: () => [{parentElement: announcement}]},
  MutationObserver: class { observe() { observed = true; } },
  setTimeout() {},
};
const dismiss = script('suppressDefaultOpenListAnnouncement');
run(dismiss, tfUrl, dismissal);
assert.equal(clicks, 1);
announcement.textContent = 'File operation failed.';
run(dismiss, tfUrl, dismissal);
assert.equal(clicks, 1);
assert.equal(observed, true);
run(dismiss, login, {...dismissal, location: new URL(login)});
assert.equal(clicks, 1);
const style = {};
const root = {};
const body = {};
const view = { parentElement: root, style: { setProperty: (name, value) => { style[name] = value; }} };
const card = { parentElement: view };
const field = {
  parentElement: card, closest: () => null, getBoundingClientRect: () => ({top:20}),
};
const loginContext = {
  location:new URL(login), document:{querySelector:() => field, getElementById:() => root, body},
  getComputedStyle: () => ({display:'flex', alignItems:'center', justifyContent:'center', flexDirection:'row'})
};
run(layout, login, loginContext);
assert.equal(style['align-items'], 'flex-start');
assert.equal(style['min-height'], '100dvh');
delete style['align-items'];
run(layout, login, {...loginContext, location:new URL('http://192.168.77.1:5244/F50')});
assert.equal(style['align-items'], undefined);
class Input {
  constructor(placeholder) { this.placeholder = placeholder; }
  getAttribute() { return null; }
  getClientRects() { return [{}]; }
  dispatchEvent() {}
  get value() { return this.val; }
  set value(text) { this.val = text; }
}
const control = 'http://192.168.77.1:9090/ui/zashboard/#/setup';
const host = new Input('Hostname');
const port = new Input('Port');
const context = {
  location: new URL(control), document:{querySelectorAll:()=> [host,port]},
  HTMLInputElement: Input, Event: class {},
};
assert.equal(run(panel, control, context), true);
assert.equal(host.value, '192.168.77.1');
assert.equal(port.value, '9090');
const top = {parentElement:null, color:'rgb(8, 9, 14)'};
const bottom = {parentElement:null, color:'rgb(235, 236, 240)'};
assert.equal(run(nav, control, {
  location:new URL(control), innerWidth:420, innerHeight:720,
  document:{body:top, elementFromPoint:(x,y)=>y < 10 || x < 140 ? top : bottom},
  getComputedStyle:element=>({backgroundColor:element.color})
}), '8,9,14|' + ['8,9,14','8,9,14','8,9,14',...Array(4).fill('235,236,240')].join('|'));
const translucent = {parentElement:top, color:'rgba(100, 120, 140, 0.2)'};
assert.equal(run(nav, control, {
  location:new URL(control), innerWidth:420, innerHeight:720,
  document:{body:top, elementFromPoint:(x,y)=>y < 10 ? translucent : null},
  getComputedStyle:element=>({backgroundColor:element.color})
}), Array(8).fill('26,31,39').join('|'));
console.log('Page compatibility checks passed (7 assertions).');
