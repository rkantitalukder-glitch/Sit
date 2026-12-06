package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

object DomScripts {

    fun waitForElementScript(targets: List<String>): String {
        val arrJson = JSONArray(targets).toString()
        return """
        (function(targetList){
          const queryDeep = (sel) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(sel))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) {
                if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
              }
            };
            visit(document);
            return out;
          };
          const getRect = (node) => {
            const rect = node.getBoundingClientRect();
            if (rect && rect.width >= 2 && rect.height >= 2) return rect;
            const style = window.getComputedStyle(node);
            if (style.display === 'contents' && node.children) {
              for (const c of Array.from(node.children)) {
                const cr = getRect(c);
                if (cr && cr.width >= 2 && cr.height >= 2) return cr;
              }
            }
            return rect;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"], [inert]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.visibility === 'collapse' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = getRect(node);
            if (!r || r.width < 2 || r.height < 2) return false;
            const vw = window.innerWidth || 1280;
            if (r.right <= 2 || r.left >= vw - 2) return false;
            return true;
          };
          const getLabel = (node) => (node.innerText || node.textContent || node.value || node.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
          for (const target of targetList) {
            if (!target) continue;
            try {
              const bySel = queryDeep(target).find(isVisible);
              if (bySel) return JSON.stringify({ match: target });
            } catch {}
            const needle = String(target).replace(/\s+/g, ' ').trim().toLowerCase();
            if (!needle) continue;
            const interactive = queryDeep('a, button, [role="button"], [role="link"], input[type="button"], input[type="submit"], [tabindex="0"]').filter(isVisible);
            if (interactive.some(n => getLabel(n) === needle || getLabel(n).includes(needle))) {
              return JSON.stringify({ match: target });
            }
            const textNodes = queryDeep('h1, h2, h3, h4, p, span, label, div').filter(isVisible);
            if (textNodes.some(n => getLabel(n) === needle || getLabel(n).includes(needle))) {
              return JSON.stringify({ match: target });
            }
          }
          return JSON.stringify({ match: null });
        })($arrJson);
        """.trimIndent()
    }

    fun clickElementScript(targets: List<String>): String {
        val arrJson = JSONArray(targets).toString()
        return """
        (function(targetList){
          const queryDeep = (sel) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(sel))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) {
                if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
              }
            };
            visit(document);
            return out;
          };
          const getRect = (node) => {
            const rect = node.getBoundingClientRect();
            if (rect && rect.width >= 2 && rect.height >= 2) return rect;
            const style = window.getComputedStyle(node);
            if (style.display === 'contents' && node.children) {
              for (const c of Array.from(node.children)) {
                const cr = getRect(c);
                if (cr && cr.width >= 2 && cr.height >= 2) return cr;
              }
            }
            return rect;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"], [inert]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.visibility === 'collapse' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = getRect(node);
            if (!r || r.width < 2 || r.height < 2) return false;
            const vw = window.innerWidth || 1280;
            return !(r.right <= 2 || r.left >= vw - 2);
          };
          const isEnabled = (n) => !n.disabled && n.getAttribute('aria-disabled') !== 'true';
          const getLabel = (n) => (n.innerText || n.textContent || n.value || n.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
          const interactiveQuery = 'a, button, [role="button"], [role="link"], [role="radio"], [role="option"], [role="menuitem"], [aria-haspopup], input[type="button"], input[type="submit"], [tabindex="0"]';
          let el = null;
          for (const target of targetList) {
            if (!target) continue;
            try {
              const bySel = queryDeep(target).filter(n => isVisible(n) && isEnabled(n));
              if (bySel.length > 0) { el = bySel[0]; break; }
            } catch {}
            const needle = String(target).replace(/\s+/g, ' ').trim().toLowerCase();
            if (!needle) continue;
            const interactive = queryDeep(interactiveQuery).filter(n => isVisible(n) && isEnabled(n));
            const exact = interactive.find(n => getLabel(n) === needle);
            if (exact) { el = exact; break; }
            const partial = interactive.find(n => getLabel(n).includes(needle));
            if (partial) { el = partial; break; }
            const fallback = queryDeep('span, div, label, p').filter(n => {
              if (!isVisible(n)) return false;
              const p = n.closest && n.closest(interactiveQuery);
              return !p || isEnabled(p);
            });
            const fbExact = fallback.find(n => getLabel(n) === needle);
            const fbPart = fallback.filter(n => getLabel(n).includes(needle));
            const picked = fbExact || (fbPart.length > 0 ? fbPart[fbPart.length - 1] : null);
            if (picked) { el = picked.closest(interactiveQuery) || picked; break; }
          }
          if (!el) return JSON.stringify({ ok: false, error: 'Not found: ' + targetList.join(' | ') });
          const clickable = el.closest(interactiveQuery) || el;
          const anchorEl = clickable.tagName === 'A' ? clickable : (clickable.closest && clickable.closest('a'));
          if (anchorEl && anchorEl.getAttribute('target') === '_blank') {
            try { anchorEl.setAttribute('target', '_self'); } catch {}
          }
          if (typeof clickable.scrollIntoView === 'function') clickable.scrollIntoView({ block: 'center', behavior: 'instant' });
          if (typeof clickable.focus === 'function') clickable.focus();
          const rect = getRect(clickable);
          const cx = rect.left + rect.width / 2;
          const cy = rect.top + rect.height / 2;
          const init = { bubbles: true, cancelable: true, composed: true, view: window, clientX: cx, clientY: cy, button: 0, detail: 1 };
          try { clickable.dispatchEvent(new PointerEvent('pointerdown', { ...init, buttons: 1, pointerId: 1, isPrimary: true })); } catch {}
          clickable.dispatchEvent(new MouseEvent('mousedown', { ...init, buttons: 1 }));
          try { clickable.dispatchEvent(new PointerEvent('pointerup', { ...init, buttons: 0, pointerId: 1, isPrimary: true })); } catch {}
          clickable.dispatchEvent(new MouseEvent('mouseup', { ...init, buttons: 0 }));
          clickable.click();
          return JSON.stringify({
            ok: true,
            tag: clickable.tagName,
            text: (clickable.innerText || clickable.textContent || '').trim().slice(0, 60),
            href: (anchorEl && (anchorEl.href || anchorEl.getAttribute('href'))) || clickable.href || clickable.getAttribute('href') || ''
          });
        })($arrJson);
        """.trimIndent()
    }

    fun readInputValuesScript(selector: String): String {
        val selJson = JSONObject.quote(selector)
        return """
        (function(sel){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          };
          const vals = queryDeep(sel).filter(n => isVisible(n) && !n.disabled).map(n => String(n.value ?? ''));
          return JSON.stringify({ values: vals });
        })($selJson);
        """.trimIndent()
    }

    fun fillInputScript(selector: String, value: String): String {
        val selJson = JSONObject.quote(selector)
        val valJson = JSONObject.quote(value)
        return """
        (function(sel, val){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          };
          const candidates = queryDeep(sel);
          const el = candidates.find(n => isVisible(n) && !n.disabled && !n.readOnly)
            || candidates.find(n => isVisible(n) && !n.disabled)
            || candidates.find(n => !n.disabled)
            || candidates[0];
          if (!el) return JSON.stringify({ ok: false, error: 'Input not found: ' + sel });
          if (typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'center', behavior: 'instant' });
          el.focus();
          try { el.click(); } catch {}
          const proto = el instanceof window.HTMLTextAreaElement ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
          const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
          const resetTracker = (node) => {
            try { if (node._valueTracker && typeof node._valueTracker.setValue === 'function') node._valueTracker.setValue('__reset__'); } catch {}
          };
          if (el.value) {
            resetTracker(el);
            if (setter) setter.call(el, ''); else el.value = '';
            el.dispatchEvent(new Event('input', { bubbles: true }));
          }
          resetTracker(el);
          if (setter) setter.call(el, val); else el.value = val;
          try {
            if (typeof InputEvent === 'function') {
              el.dispatchEvent(new InputEvent('beforeinput', { bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: val }));
              el.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: val }));
            } else {
              el.dispatchEvent(new Event('input', { bubbles: true }));
            }
          } catch {
            el.dispatchEvent(new Event('input', { bubbles: true }));
          }
          el.dispatchEvent(new Event('change', { bubbles: true }));
          return JSON.stringify({ ok: true, value: el.value });
        })($selJson, $valJson);
        """.trimIndent()
    }

    fun fillPasswordReactSafeScript(password: String): String {
        val pwdJson = JSONObject.quote(password)
        return """
        (function(val){
          const inputs = [];
          const visit = (root) => {
            if (!root || typeof root.querySelectorAll !== 'function') return;
            inputs.push(...Array.from(root.querySelectorAll('input')));
            const all = root.querySelectorAll('*');
            for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
          };
          visit(document);
          const getMeta = (i) => {
            const parts = [i.placeholder, i.getAttribute('aria-label'), i.name, i.id, i.getAttribute('autocomplete')];
            if (i.labels) for (const l of Array.from(i.labels)) parts.push(l.innerText || l.textContent || '');
            return parts.filter(Boolean).join(' ').toLowerCase();
          };
          const pwdEl = inputs.find(i => {
            if (i.disabled || i.readOnly) return false;
            let cur = i;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = i.getBoundingClientRect();
            if (r.width <= 16 || r.height <= 8) return false;
            return (i.type || '').toLowerCase() === 'password' || getMeta(i).includes('password');
          });
          if (!pwdEl) return JSON.stringify({ found: false, filled: false });
          if (typeof pwdEl.scrollIntoView === 'function') pwdEl.scrollIntoView({ block: 'center', behavior: 'instant' });
          pwdEl.focus();
          try { pwdEl.click(); } catch {}
          try { if (pwdEl._valueTracker && typeof pwdEl._valueTracker.setValue === 'function') pwdEl._valueTracker.setValue('__reset__'); } catch {}
          const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
          if (setter) setter.call(pwdEl, val); else pwdEl.value = val;
          try {
            if (typeof InputEvent === 'function') {
              pwdEl.dispatchEvent(new InputEvent('beforeinput', { bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: val }));
              pwdEl.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: val }));
            } else {
              pwdEl.dispatchEvent(new Event('input', { bubbles: true }));
            }
          } catch { pwdEl.dispatchEvent(new Event('input', { bubbles: true })); }
          pwdEl.dispatchEvent(new Event('change', { bubbles: true }));
          return JSON.stringify({ found: true, filled: String(pwdEl.value || '') === val });
        })($pwdJson);
        """.trimIndent()
    }

    fun selectDobRolePrepScript(role: String, candidates: List<String>): String {
        val roleJson = JSONObject.quote(role)
        val candJson = JSONArray(candidates).toString()
        return """
        (function(role, candidates){
          const MONTHS = ['january','february','march','april','may','june','july','august','september','october','november','december'];
          const queryDeep = (sel) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(sel))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const getRect = (node) => {
            const r = node.getBoundingClientRect();
            if (r && r.width >= 2 && r.height >= 2) return r;
            const s = window.getComputedStyle(node);
            if (s.display === 'contents' && node.children) {
              for (const c of Array.from(node.children)) {
                const cr = getRect(c);
                if (cr && cr.width >= 2 && cr.height >= 2) return cr;
              }
            }
            return r;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = getRect(node);
            return r && r.width >= 2 && r.height >= 2;
          };
          const isDedicated = (n) => n.tagName === 'SELECT' || n.tagName === 'INPUT' || n.getAttribute('role') === 'combobox' || n.hasAttribute('aria-haspopup');
          const maxW = Math.max(640, (window.innerWidth || 1280) * 0.96);
          const raw = queryDeep('select, input:not([type="hidden"]):not([type="password"]), [role="combobox"], [role="button"], [aria-haspopup="listbox"], [aria-haspopup="menu"], button, [tabindex="0"]').filter(isVisible);
          const parsed = [];
          for (const c of raw) {
            if (c.disabled) continue;
            if (c.getAttribute('role') !== 'combobox' && c.querySelector('[role="combobox"], [aria-haspopup="listbox"], [aria-haspopup="menu"], select')) continue;
            const r = getRect(c);
            if (c.tagName !== 'SELECT' && (r.height > 96 || r.height < 20 || r.width < 45 || r.width > maxW)) continue;
            const t = [c.innerText || c.textContent || '', c.getAttribute('aria-label') || '', c.getAttribute('placeholder') || '', c.getAttribute('name') || '', c.getAttribute('id') || '', c.getAttribute('autocomplete') || '', c.value || ''].join(' ').replace(/\s+/g, ' ').trim().toLowerCase();
            if (!t || /continue|already have|save login|log in|sign in|sign up|terms|privacy|cookie|meta platforms|©|email|password/.test(t)) continue;
            let detectedRole = '';
            if (/\byear\b|\byyyy\b|bday-year/.test(t) || (/\b(19\d\d|20\d\d)\b/.test(t) && t.length < 40)) detectedRole = 'year';
            else if (/\bmonth\b|\bmm\b|bday-month/.test(t) || MONTHS.some(mn => t.includes(mn))) detectedRole = 'month';
            else if (/\bday\b|\bdd\b|bday-day/.test(t) || (/\b([12]?\d|3[01])\b/.test(t) && (isDedicated(c) || c.getAttribute('role') === 'button'))) detectedRole = 'day';
            parsed.push({ el: c, role: detectedRole, rect: r, prio: isDedicated(c) ? 2 : 1 });
          }
          const matches = parsed.filter(i => i.role === role).sort((a, b) => b.prio - a.prio);
          let entry = matches[0] || null;
          if (!entry) {
            const selects = parsed.filter(i => isDedicated(i.el));
            if (selects.length >= 3) {
              if (role === 'year') entry = selects.slice().sort((a, b) => b.rect.width - a.rect.width)[0];
              else if (role === 'month') entry = selects[0];
              else entry = selects[1];
            }
          }
          if (!entry) return JSON.stringify({ ok: false, missing: true });
          const el = entry.el;
          const curTxt = String(el.value || el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
          const lower = curTxt.toLowerCase();
          if (role === 'year') {
            const m = curTxt.match(/\b(19\d\d|20\d\d)\b/);
            if (m && Number(m[1]) >= 1940 && Number(m[1]) <= 2006) return JSON.stringify({ ok: true, done: true, year: Number(m[1]) });
          } else if (role === 'month' && lower && !lower.includes('month') && (MONTHS.some(mn => lower.includes(mn) || lower.includes(mn.slice(0,3))) || /^(1[0-2]|0?[1-9])$/.test(lower))) {
            return JSON.stringify({ ok: true, done: true });
          } else if (role === 'day' && lower && !lower.includes('day') && /\b([12]?\d|3[01])\b/.test(lower) && !/\b(19\d\d|20\d\d)\b/.test(lower)) {
            return JSON.stringify({ ok: true, done: true });
          }
          if (el.tagName === 'SELECT') {
            const lowerCands = candidates.map(c => String(c).trim().toLowerCase());
            const opt = Array.from(el.options || []).find(o => {
              const ov = String(o.value || '').trim().toLowerCase();
              const ot = String(o.textContent || '').trim().toLowerCase();
              return lowerCands.some(c => ov === c || ot === c || ot.startsWith(c));
            });
            if (!opt) return JSON.stringify({ ok: false, error: 'Select option missing' });
            const setter = Object.getOwnPropertyDescriptor(window.HTMLSelectElement.prototype, 'value')?.set;
            if (setter) setter.call(el, opt.value); else el.value = opt.value;
            el.dispatchEvent(new Event('input', { bubbles: true }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
            return JSON.stringify({ ok: true, done: true });
          }
          if (el.tagName === 'INPUT' && el.getAttribute('role') !== 'combobox') {
            const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
            if (setter) setter.call(el, String(candidates[0])); else el.value = String(candidates[0]);
            el.dispatchEvent(new Event('input', { bubbles: true }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
            return JSON.stringify({ ok: true, done: true });
          }
          if (typeof el.scrollIntoView === 'function') el.scrollIntoView({ block: 'center', behavior: 'instant' });
          el.focus();
          el.click();
          return JSON.stringify({ ok: true, done: false });
        })($roleJson, $candJson);
        """.trimIndent()
    }

    fun selectDobDropdownOptionScript(role: String, candidates: List<String>, dir: Int): String {
        val roleJson = JSONObject.quote(role)
        val candJson = JSONArray(candidates).toString()
        return """
        (function(role, candidates, dir){
          const lowerCands = candidates.map(c => String(c).trim().toLowerCase());
          const queryDeep = (sel) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(sel))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r && r.width >= 2 && r.height >= 2;
          };
          const opts = queryDeep('[role="option"], [role="menuitem"], [role="menuitemradio"], [role="radio"], [role="button"], li, button, a, span, div').filter(el => {
            const er = (el.getAttribute('role') || '').toLowerCase();
            if (el.hasAttribute('aria-haspopup') || er === 'combobox') return false;
            if (el.closest && el.closest('[aria-haspopup]') && !el.closest('[role="listbox"], [role="menu"]')) return false;
            return isVisible(el);
          });
          const matches = opts.filter(n => {
            const t = (n.innerText || n.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
            const dv = (n.getAttribute('data-value') || '').trim().toLowerCase();
            const al = (n.getAttribute('aria-label') || '').trim().toLowerCase();
            return lowerCands.some(c => t === c || dv === c || al === c);
          });
          const exact = matches.find(n => ['OPTION','LI','BUTTON','A'].includes(n.tagName) || ['option','menuitem','menuitemradio','radio','button'].includes(n.getAttribute('role') || '')) || matches[matches.length - 1];
          if (exact) {
            const clickable = exact.closest('[role="option"], [role="menuitem"], [role="menuitemradio"], [role="radio"], [role="button"], li, button, a, [tabindex]') || exact;
            if (!clickable.hasAttribute('aria-haspopup') && clickable.getAttribute('role') !== 'combobox') {
              if (typeof clickable.scrollIntoView === 'function') clickable.scrollIntoView({ block: 'center', behavior: 'instant' });
              clickable.click();
              return JSON.stringify({ status: 'clicked' });
            }
          }
          const sample = opts.find(n => {
            const t = (n.innerText || n.textContent || '').trim();
            if (role === 'year') return /^(19\d\d|20[0-2]\d)$/.test(t);
            if (role === 'day') return /^([12]?\d|3[01])$/.test(t);
            return /^(january|february|march|april|may|june|july|august|september|october|november|december)/i.test(t);
          });
          if (sample) {
            let sc = sample.parentElement;
            while (sc && sc !== document.body && sc !== document.documentElement) {
              if (sc.scrollHeight > sc.clientHeight + 12) {
                const prev = sc.scrollTop;
                sc.scrollTop = Math.max(0, prev + Math.max(200, Math.round(sc.clientHeight * 0.65)) * (dir >= 0 ? 1 : -1));
                if (sc.scrollTop !== prev) {
                  sc.dispatchEvent(new Event('scroll', { bubbles: true }));
                  return JSON.stringify({ status: 'scrolled', moved: true });
                }
              }
              sc = sc.parentElement;
            }
            window.scrollBy(0, 220 * (dir >= 0 ? 1 : -1));
            return JSON.stringify({ status: 'scrolled', moved: false });
          }
          return JSON.stringify({ status: 'waiting' });
        })($roleJson, $candJson, $dir);
        """.trimIndent()
    }

    fun fillDetailsNameAndReadUsernameScript(nameValue: String): String {
        val nameJson = JSONObject.quote(nameValue)
        return """
        (function(val){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          };
          const getMeta = (inp) => {
            const parts = [inp.name, inp.id, inp.placeholder, inp.getAttribute('aria-label'), inp.getAttribute('autocomplete')];
            if (inp.labels) for (const l of Array.from(inp.labels)) parts.push(l.innerText || l.textContent || '');
            let box = inp.parentElement;
            for (let d = 0; d < 3 && box; d++) {
              const txt = (box.innerText || box.textContent || '').trim();
              if (txt && txt.length < 80) { parts.push(txt); break; }
              box = box.parentElement;
            }
            return parts.filter(Boolean).join(' ').replace(/\s+/g, ' ').toLowerCase();
          };
          const visibleInputs = queryDeep('input:not([type="hidden"]):not([type="password"]):not([type="checkbox"]):not([type="radio"]):not([type="submit"])').filter(isVisible);
          visibleInputs.sort((a, b) => a.getBoundingClientRect().top - b.getBoundingClientRect().top);
          let usernameInput = visibleInputs.find(inp => getMeta(inp).includes('username')) || null;
          if (!usernameInput && visibleInputs.length >= 2 && (visibleInputs[0].value || '').trim()) usernameInput = visibleInputs[0];
          const detectedUsername = usernameInput ? String(usernameInput.value || '').trim() : '';
          let nameInput = visibleInputs.find(inp => {
            if (inp === usernameInput || inp.disabled || inp.readOnly) return false;
            const m = getMeta(inp);
            return m.includes('name (optional)') || m.includes('full name') || inp.getAttribute('autocomplete') === 'name' || (m.includes('name') && !m.includes('username'));
          }) || null;
          if (!nameInput && usernameInput) {
            const uTop = usernameInput.getBoundingClientRect().top;
            nameInput = visibleInputs.find(inp => inp !== usernameInput && !inp.disabled && !inp.readOnly && inp.getBoundingClientRect().top >= uTop - 4) || null;
          }
          if (!nameInput && !usernameInput && visibleInputs.length > 0) {
            nameInput = visibleInputs.find(inp => !inp.disabled && !inp.readOnly && !(inp.value || '').trim()) || null;
          }
          if (!nameInput) return JSON.stringify({ ok: true, hasNameField: false, username: detectedUsername });
          nameInput.focus();
          try { nameInput.click(); } catch {}
          const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
          try { if (nameInput._valueTracker) nameInput._valueTracker.setValue('__reset__'); } catch {}
          if (setter) setter.call(nameInput, val); else nameInput.value = val;
          nameInput.dispatchEvent(new Event('input', { bubbles: true }));
          nameInput.dispatchEvent(new Event('change', { bubbles: true }));
          return JSON.stringify({ ok: true, hasNameField: true, username: detectedUsername, filledName: nameInput.value });
        })($nameJson);
        """.trimIndent()
    }

    fun fillOtpCodeScript(code: String): String {
        val codeJson = JSONObject.quote(code)
        return """
        (function(otp){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          };
          const setVal = (el, val) => {
            el.focus();
            const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
            try { if (el._valueTracker) el._valueTracker.setValue('__reset__'); } catch {}
            if (setter) setter.call(el, val); else el.value = val;
            el.dispatchEvent(new Event('input', { bubbles: true }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
          };
          const allInputs = queryDeep('input:not([type="hidden"]):not([type="password"]):not([type="checkbox"]):not([type="radio"])').filter(el => isVisible(el) && !el.disabled && !el.readOnly);
          const singleChar = allInputs.filter(el => el.maxLength === 1 || el.getAttribute('maxlength') === '1');
          if (singleChar.length >= otp.length) {
            for (let i = 0; i < otp.length; i++) setVal(singleChar[i], otp[i]);
            return JSON.stringify({ ok: true, mode: 'multi' });
          }
          if (allInputs.length >= otp.length && allInputs.length <= 8) {
            for (let i = 0; i < otp.length; i++) setVal(allInputs[i], otp[i]);
            return JSON.stringify({ ok: true, mode: 'multi-fallback' });
          }
          const single = allInputs.find(el => {
            const m = [el.name, el.id, el.placeholder, el.getAttribute('aria-label'), el.getAttribute('autocomplete')].filter(Boolean).join(' ').toLowerCase();
            return m.includes('code') || m.includes('otp') || m.includes('one-time-code');
          }) || allInputs[0];
          if (!single) return JSON.stringify({ ok: false, error: 'OTP input not found' });
          setVal(single, otp);
          return JSON.stringify({ ok: true, mode: 'single' });
        })($codeJson);
        """.trimIndent()
    }

    fun getMuseVerificationStateScript(): String = """
        (function(){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          };
          const url = window.location.href || '';
          const bodyLower = ((document.body && document.body.innerText) || '').replace(/\s+/g, ' ').toLowerCase();
          const waitlistPhrases = ['join the waiting list for muse', 'join waiting list', 'join the waitlist for muse', 'join the waitlist', "you're on the waiting list", "you've joined the waiting list", "isn't available in your country", 'not available in your country or region'];
          const onWaitlist = waitlistPhrases.some(p => bodyLower.includes(p)) || (url.toLowerCase().includes('muse.ai/access') && !bodyLower.includes('enter your code'));
          const errorPhrases = ['incorrect code', 'invalid code', 'wrong code', 'code has expired', 'code expired', "that code didn't work"];
          const matchedError = errorPhrases.find(p => bodyLower.includes(p)) || '';
          const otpInputs = queryDeep('input:not([type="hidden"]):not([type="password"]):not([type="checkbox"]):not([type="radio"])').filter(isVisible);
          const enabledOtp = otpInputs.filter(n => !n.disabled && !n.readOnly);
          const btns = queryDeep('button, [role="button"], input[type="submit"]').filter(isVisible);
          const submitBtns = btns.filter(n => {
            const l = (n.innerText || n.textContent || n.value || '').trim().toLowerCase();
            return n.type === 'submit' || ['confirm','verify','continue','next'].some(s => l.includes(s));
          });
          const hasEnabledSubmit = submitBtns.some(b => !b.disabled && b.getAttribute('aria-disabled') !== 'true');
          const hasSpinner = queryDeep('[role="progressbar"], [aria-busy="true"]').some(isVisible);
          return JSON.stringify({
            url: url,
            onWaitlist: onWaitlist,
            hasError: Boolean(matchedError),
            errorText: matchedError,
            isLoading: document.readyState !== 'complete' || hasSpinner,
            hasEnabledOtpInputs: enabledOtp.length > 0,
            hasEnabledSubmitBtn: hasEnabledSubmit
          });
        })();
    """.trimIndent()

    fun getMuseCheckpointStateScript(): String = """
        (function(){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            if (node.closest && node.closest('[aria-hidden="true"]')) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          };
          const url = window.location.href || '';
          const bodyLower = ((document.body && document.body.innerText) || '').replace(/\s+/g, ' ').toLowerCase();
          const waitlistPhrases = ['join the waiting list for muse', 'join waiting list', 'join the waitlist for muse', 'join the waitlist', "you're on the waiting list", "you've joined the waiting list", "isn't available in your country", 'not available in your country or region'];
          const onWaitlist = waitlistPhrases.some(p => bodyLower.includes(p)) || (url.toLowerCase().includes('muse.ai/access') && !bodyLower.includes('enter your code') && !bodyLower.includes('selfie') && !bodyLower.includes('human verification'));

          const errorPhrases = ['incorrect code', 'invalid code', 'wrong code', 'code has expired', 'code expired', "that code didn't work"];
          const matchedError = errorPhrases.find(p => bodyLower.includes(p)) || '';

          const otpInputs = queryDeep('input:not([type="hidden"]):not([type="password"]):not([type="checkbox"]):not([type="radio"]):not([type="file"])').filter(n => isVisible(n) && !n.disabled && !n.readOnly);
          const btns = queryDeep('button, [role="button"], input[type="submit"]').filter(isVisible);
          const submitBtns = btns.filter(n => {
            const l = (n.innerText || n.textContent || n.value || '').trim().toLowerCase();
            return n.type === 'submit' || ['confirm','verify','continue','next','submit'].some(s => l.includes(s));
          });
          const hasEnabledSubmit = submitBtns.some(b => !b.disabled && b.getAttribute('aria-disabled') !== 'true');

          const fileInputs = queryDeep('input[type="file"]');
          const hasFileInput = fileInputs.length > 0;
          const fileAttachedCount = fileInputs.reduce((acc, inp) => acc + (inp.files ? inp.files.length : 0), 0);
          const hasBlobPreview = queryDeep('img').some(img => {
            const src = (img.getAttribute('src') || '').toLowerCase();
            return (src.startsWith('blob:') || src.startsWith('data:image')) && isVisible(img);
          });

          const selfiePhrases = ['upload your selfie', 'upload a selfie', 'take a selfie', 'upload photo', 'upload a photo', 'selfie'];
          const needsSelfieUpload = !onWaitlist && (selfiePhrases.some(p => bodyLower.includes(p)) || hasFileInput);

          const captchaFrames = queryDeep('iframe[src*="recaptcha" i], iframe[src*="hcaptcha" i], iframe[src*="arkose" i], iframe[src*="turnstile" i], iframe[title*="recaptcha" i], [class*="g-recaptcha"], [class*="h-captcha"], [data-sitekey]').filter(isVisible);
          const captchaTokens = queryDeep('textarea[name="g-recaptcha-response"], textarea[name="h-captcha-response"], input[name="cf-turnstile-response"]');
          const hasTokenValue = captchaTokens.some(t => (t.value || '').trim().length > 10);
          const captchaPhrases = ["i'm not a robot", 'complete the captcha', 'solve the puzzle', 'verify you are human'];
          const hasCaptcha = !onWaitlist && (captchaFrames.length > 0 || captchaPhrases.some(p => bodyLower.includes(p)));

          const humanPhrases = ['human verification', "confirm you're human", 'confirm you are human', "help us confirm", "let's confirm it's you", 'confirm your identity', 'security check', 'suspended', 'appeal'];
          const needsHumanConfirm = !onWaitlist && !needsSelfieUpload && !hasCaptcha && humanPhrases.some(p => bodyLower.includes(p));

          const hasSpinner = queryDeep('[role="progressbar"], [aria-busy="true"]').some(isVisible);
          return JSON.stringify({
            url: url,
            onWaitlist: onWaitlist,
            hasError: Boolean(matchedError),
            errorText: matchedError,
            isLoading: document.readyState !== 'complete' || hasSpinner,
            hasEnabledOtpInputs: otpInputs.length > 0,
            hasEnabledSubmitBtn: hasEnabledSubmit,
            needsHumanConfirm: needsHumanConfirm,
            hasCaptcha: hasCaptcha,
            captchaSolved: hasTokenValue,
            needsSelfieUpload: needsSelfieUpload,
            hasFileInput: hasFileInput,
            hasUploadedPreview: fileAttachedCount > 0 || hasBlobPreview
          });
        })();
    """.trimIndent()

    fun injectSelfieFileDataTransferScript(base64Jpeg: String, fileName: String = "selfie.jpg"): String {
        val b64Json = JSONObject.quote(base64Jpeg)
        val nameJson = JSONObject.quote(fileName)
        return """
        (function(b64, fname){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const inputs = queryDeep('input[type="file"]');
          if (!inputs.length) return JSON.stringify({ ok: false, reason: 'no_file_input' });
          try {
            const binStr = atob(b64);
            const len = binStr.length;
            const bytes = new Uint8Array(len);
            for (let i = 0; i < len; i++) bytes[i] = binStr.charCodeAt(i);
            const file = new File([bytes], fname, { type: 'image/jpeg', lastModified: Date.now() });
            const dt = new DataTransfer();
            dt.items.add(file);
            let applied = 0;
            for (const inp of inputs) {
              try {
                inp.files = dt.files;
                inp.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                inp.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                applied++;
              } catch {}
            }
            return JSON.stringify({ ok: applied > 0, applied: applied, count: inputs[0].files ? inputs[0].files.length : 0 });
          } catch (e) {
            return JSON.stringify({ ok: false, reason: String(e) });
          }
        })($b64Json, $nameJson);
        """.trimIndent()
    }

    fun getElementTapPointScript(targets: List<String>): String {
        val arrJson = JSONArray(targets).toString()
        return """
        (function(targetList){
          const queryDeep = (s) => {
            const out = [];
            const visit = (root) => {
              if (!root || typeof root.querySelectorAll !== 'function') return;
              try { out.push(...Array.from(root.querySelectorAll(s))); } catch { return; }
              const all = root.querySelectorAll('*');
              for (let i = 0; i < all.length; i++) if (all[i] && all[i].shadowRoot) visit(all[i].shadowRoot);
            };
            visit(document);
            return out;
          };
          const isVisible = (node) => {
            if (!node) return false;
            let cur = node;
            while (cur && cur.nodeType === 1) {
              const s = window.getComputedStyle(cur);
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              cur = cur.parentElement;
            }
            const r = node.getBoundingClientRect();
            return r.width > 2 && r.height > 2;
          };
          const getLabel = (n) => (n.innerText || n.textContent || n.value || n.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
          for (const target of targetList) {
            try {
              const bySel = queryDeep(target).find(isVisible);
              if (bySel) {
                bySel.scrollIntoView({ block: 'center', behavior: 'instant' });
                const r = bySel.getBoundingClientRect();
                return JSON.stringify({ ok: true, x: r.left + r.width / 2, y: r.top + r.height / 2 });
              }
            } catch {}
            const needle = String(target).toLowerCase();
            const interactive = queryDeep('button, [role="button"], label, a, input[type="button"], input[type="submit"], [tabindex="0"]').filter(isVisible);
            const hit = interactive.find(n => getLabel(n).includes(needle));
            if (hit) {
              hit.scrollIntoView({ block: 'center', behavior: 'instant' });
              const r = hit.getBoundingClientRect();
              return JSON.stringify({ ok: true, x: r.left + r.width / 2, y: r.top + r.height / 2 });
            }
          }
          return JSON.stringify({ ok: false });
        })($arrJson);
        """.trimIndent()
    }

    fun detectRateLimitScript(): String = """
        (function(){
          const url = (window.location.href || '').toLowerCase();
          const bodyLower = ((document.body && document.body.innerText) || '').replace(/\s+/g, ' ').toLowerCase();
          if (bodyLower.includes('join the waiting list for muse') || bodyLower.includes("isn't available in your country")) {
            return JSON.stringify({ limited: false, reason: '' });
          }
          const phrases = ['too many requests', "you're temporarily blocked", 'temporarily blocked', 'temporarily restricted', 'we limit how often', 'rate limit', 'http 429', 'error 429', 'please wait a few minutes', 'unusual activity detected', 'action blocked'];
          const hit = phrases.find(p => bodyLower.includes(p)) || '';
          if (hit) return JSON.stringify({ limited: true, reason: hit });
          if (url.includes('/checkpoint/') || url.includes('rate_limit')) return JSON.stringify({ limited: true, reason: url });
          return JSON.stringify({ limited: false, reason: '' });
        })();
    """.trimIndent()
}
