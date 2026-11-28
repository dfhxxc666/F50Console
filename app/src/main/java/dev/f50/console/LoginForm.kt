package dev.f50.console

import org.json.JSONObject

/**
 * Capture a descriptor before saving credentials. On later visits the same
 * document URL, control attributes and form action must still match.
 */
fun loginScript(expectedUrl: String, saved: JSONObject?, submit: Boolean, service: Service): String {
    val credentials = saved?.toString() ?: "null"
    val panel = service == Service.CLASH
    val luci = service == Service.LUCI
    return """
        (() => {
          const expected = ${JSONObject.quote(expectedUrl)};
          const saved = $credentials;
          if (location.href !== expected || window.top !== window || document.contentType !== 'text/html') return null;

          const shown = el => !!el && !!el.getClientRects().length && getComputedStyle(el).visibility === 'visible';
          const visible = el => shown(el) && !el.disabled && !el.readOnly;
          const attr = el => el ? [el.tagName, el.id, el.getAttribute('name') || '',
              el.getAttribute('type') || '', el.getAttribute('autocomplete') || '',
              el.getAttribute('placeholder') || '', el.getAttribute('aria-label') || ''] : null;
          const inputs = [...document.querySelectorAll('input')].filter(visible);
          const sensitive = inputs.filter(el => el.type === 'password' ||
            ($panel && el.type === 'text' && /secret|密钥|密码/i.test(attr(el).join(' '))));
          if (sensitive.length !== 1) return null;
          const password = sensitive[0];
          if ($luci && password.name !== 'luci_password') return null;
          const form = password.form;
          const scope = form || document;
          const candidates = inputs.filter(el => el !== password && (!form || el.form === form));
          if (candidates.some(el => /one-time-code|otp|captcha|verification|验证码/i.test(attr(el).join(' ')))) return null;
          const users = candidates.filter(el => ['text', 'email', 'tel'].includes(el.type) &&
            /user|account|login|username|用户名|账号/i.test(attr(el).join(' ')));
          if (users.length > 1) return null;
          const user = users[0] || null;
          const controllers = $panel ? candidates.filter(el =>
            ['text', 'url'].includes(el.type) &&
            /controller|backend|url|api\s|地址|后端/i.test(attr(el).join(' '))) : [];
          if (controllers.length > 1) return null;
          const controller = controllers[0] || null;
          if ($luci && user?.name !== 'luci_username') return null;
          const buttons = [...scope.querySelectorAll('button, input[type="submit"], [role="button"]')].filter(shown);
          const labeledButtons = buttons.filter(el => /^(log\s*in|sign\s*in|登录|登陆|connect|连接|添加(后端|控制器)?|add( (backend|controller))?|save|保存|submit|提交|确认)$/i
            .test((el.innerText || el.value || el.getAttribute('aria-label') || '').trim()));
          const submits = buttons.filter(el => el.type === 'submit' && el.form === form);
          const usable = labeledButtons.length ? labeledButtons : submits;
          if (usable.length !== 1) return null;
          const button = usable[0];
          const action = form ? new URL(button.getAttribute('formaction') || form.action, location.href) : null;
          if (action && action.origin !== location.origin) return null;
          if ($luci && action && !/^\/cgi-bin\/luci(?:\/|$)/.test(action.pathname)) return null;
          const method = form ? (button.getAttribute('formmethod') || form.method).toLowerCase() : '';
          const descriptor = JSON.stringify([$luci ? '/cgi-bin/luci' : location.pathname, location.hash,
            $luci ? '/cgi-bin/luci' : action?.pathname || '', method,
            attr(password), attr(user), attr(controller), attr(button)]);
          if (!saved) return {descriptor, user: !!user, controller: !!controller};
          if (saved.descriptor !== descriptor || (user && !saved.user)) return null;

          const fill = (el, value) => {
            if (!el) return;
            const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
            setter.call(el, value);
            el.dispatchEvent(new Event('input', {bubbles:true}));
            el.dispatchEvent(new Event('change', {bubbles:true}));
          };
          if ($submit && form && method !== 'post' && button.type === 'submit') return null;
          fill(user, saved.user);
          if (controller && !controller.value) fill(controller, location.origin);
          fill(password, saved.password);
          if ($submit) {
            if (button.disabled) return {filled:true};
            button.click();
            return {submitted:true};
          }
          return {filled:true};
        })()
    """.trimIndent()
}
