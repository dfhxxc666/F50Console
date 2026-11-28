
const vm = require('node:vm');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const template = fs.readFileSync(require('node:path').join(__dirname, '../app/src/main/java/dev/f50/console/LoginForm.kt'), 'utf8').split('"""')[1];
const url = 'http://192.168.77.1/cgi-bin/luci/admin/services/openclash';
function test(actual, expected, data, opts = {}) {
  const location = new URL(actual);
  class Input {
    constructor(name, type) {
      Object.assign(this, { name, type, id: name, tagName: 'INPUT' });
    }
    getClientRects() { return [{}]; }
    getAttribute(key) { return this[key] || null; }
    dispatchEvent() {}
    get value() { return this.valueState; }
    set value(value) { this.valueState = value; }
  }
  const user = new Input('luci_username', 'text');
  const password = new Input('luci_password', 'password');
  const button = new Input('login', 'submit');
  button.innerText = 'Login';
  let clicks = 0;
  button.click = () => { clicks += 1; };
  const form = { action: opts.action || actual, method: 'post', querySelectorAll: () => [button] };
  for (const el of [user, password, button]) el.form = form;
  const otp = new Input('otp', 'text');
  otp.form = form;
  const window = {};
  window.top = window;
  const program = template
    .replace(/\x24\{JSONObject.quote\(expectedUrl\)\}/, JSON.stringify(expected))
    .replace(/\x24credentials/g, () => JSON.stringify(data))
    .replace(/\x24panel/g, 'false')
    .replace(/\x24luci/g, 'true')
    .replace(/\x24submit/g, String(!!data));
  const value = vm.runInNewContext(program, {
    window, location, URL, getComputedStyle: () => ({visibility:'visible'}), HTMLInputElement: Input,
    document: { contentType: 'text/html', querySelectorAll: () => opts.otp ? [user,password,otp] : [user,password] },
    Event: class {}
  });
  return { value, clicks, password: password.value };
}
const enrollment = test(url, url, null);
assert.ok(enrollment.value.descriptor);
const credentials = { descriptor: enrollment.value.descriptor, user: 'test-user', password: 'fake-test-only' };
assert.equal(test(url, url, credentials).clicks, 1);
const root = 'http://192.168.77.1/cgi-bin/luci/';
assert.equal(test(root, root, credentials).clicks, 1);
assert.equal(test(root, url, credentials).password, undefined);
assert.equal(test(url, url, credentials, { otp: true }).password, undefined);
assert.equal(test(url, url, credentials, { action: 'http://192.168.0.1/' }).password, undefined);
assert.equal(test(url, url, {...credentials, descriptor: 'changed'}).password, undefined);
console.log('Login form checks passed (6 assertions plus enrollment).');
