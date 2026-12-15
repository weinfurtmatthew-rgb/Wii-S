/*
 * dc-runtime.js — a tiny stand-in renderer so the Claude Design mockup files
 * (design/mockup-source/*.dc.html) open in any browser, straight from disk.
 *
 * It understands the subset of the format the mockups use:
 *   {{path}} holes, <sc-for list as>, <sc-if value>, <dc-import name ...props>,
 *   onClick/onChange handlers, class Component extends DCLogic { renderVals() }.
 *
 * Reference tooling only. Do NOT copy this into the app.
 */
(function () {
  'use strict';

  var WHOLE = /^\s*\{\{([^}]*)\}\}\s*$/;
  var HOLE = /\{\{([^}]*)\}\}/g;
  var defs = {};

  class DCLogic {
    constructor(props) { this.props = props || {}; this.state = {}; }
    setState() {}
    forceUpdate() {}
  }

  function lookup(expr, scope) {
    var p = String(expr).trim();
    if (p === 'true') return true;
    if (p === 'false') return false;
    if (p === 'null') return null;
    if (/^-?\d+(\.\d+)?$/.test(p)) return Number(p);
    if (/^(['"]).*\1$/.test(p)) return p.slice(1, -1);
    return p.split('.').reduce(function (o, k) { return o == null ? undefined : o[k]; }, scope);
  }

  function interp(str, scope) {
    return str.replace(HOLE, function (_, p) {
      var v = lookup(p, scope);
      return v == null ? '' : String(v);
    });
  }

  function resolveAttr(value, scope) {
    var m = WHOLE.exec(value || '');
    return m ? lookup(m[1], scope) : interp(value || '', scope);
  }

  function camel(name) {
    return name.replace(/-([a-z])/g, function (_, c) { return c.toUpperCase(); });
  }

  function getDef(name) {
    if (defs[name]) return defs[name];
    var src = (window.DC_SOURCES || {})[name];
    if (!src) throw new Error('No mockup source named ' + name);
    var doc = new DOMParser().parseFromString(src, 'text/html');
    var root = doc.querySelector('x-dc');
    var helmet = root.querySelector('helmet');
    if (helmet) helmet.remove();
    var script = doc.querySelector('script[data-dc-script]');
    var Component = new Function('DCLogic', script.textContent + '\nreturn Component;')(DCLogic);
    defs[name] = { nodes: Array.prototype.slice.call(root.childNodes), Component: Component, title: doc.title };
    return defs[name];
  }

  function renderChildren(parent, scope, out) {
    parent.childNodes.forEach(function (c) {
      var r = renderNode(c, scope);
      if (r) out.appendChild(r);
    });
    return out;
  }

  function renderNode(node, scope) {
    if (node.nodeType === 3) return document.createTextNode(interp(node.nodeValue, scope));
    if (node.nodeType !== 1) return null;
    var tag = node.localName;

    if (tag === 'sc-for') {
      var list = resolveAttr(node.getAttribute('list'), scope) || [];
      var as = node.getAttribute('as') || 'item';
      var frag = document.createDocumentFragment();
      list.forEach(function (item, i) {
        var s = Object.create(scope);
        s[as] = item;
        s.$index = i;
        renderChildren(node, s, frag);
      });
      return frag;
    }

    if (tag === 'sc-if') {
      var f = document.createDocumentFragment();
      if (resolveAttr(node.getAttribute('value'), scope)) renderChildren(node, scope, f);
      return f;
    }

    if (tag === 'dc-import') {
      var props = {};
      Array.prototype.forEach.call(node.attributes, function (a) {
        if (a.name === 'name' || a.name.indexOf('hint-') === 0) return;
        props[camel(a.name)] = resolveAttr(a.value, scope);
      });
      var host = document.createElement('div');
      host.style.display = 'contents';
      mount(host, node.getAttribute('name'), props);
      return host;
    }

    var el = document.createElementNS(node.namespaceURI, tag);
    Array.prototype.forEach.call(node.attributes, function (a) {
      var n = a.name;
      if (n.indexOf('hint-') === 0) return;
      var m = WHOLE.exec(a.value);
      if (n.indexOf('on') === 0 && m) {
        var fn = lookup(m[1], scope);
        if (typeof fn === 'function') {
          var ev = n.slice(2).toLowerCase();
          if (ev === 'change' && (tag === 'input' || tag === 'textarea')) ev = 'input';
          el.addEventListener(ev, fn);
        }
        return;
      }
      if (m) {
        var v = lookup(m[1], scope);
        if (v === false || v == null) return;
        if (v === true) { el.setAttribute(n, ''); return; }
        el.setAttribute(n, String(v));
        if (n === 'value' && 'value' in el) el.value = String(v);
        return;
      }
      var val = interp(a.value, scope);
      if (n === 'href') val = val.replace(/\.dc\.html(?=$|#)/, '.html');
      el.setAttribute(n, val);
    });
    return renderChildren(node, scope, el);
  }

  function mount(host, name, props) {
    var def = getDef(name);
    var inst = new def.Component(props || {});
    if (!inst.state) inst.state = {};
    function render() {
      var active = document.activeElement;
      var id = active && host.contains(active) ? active.id : '';
      var sel = id && typeof active.selectionStart === 'number' ? [active.selectionStart, active.selectionEnd] : null;
      var vals = inst.renderVals ? inst.renderVals() : {};
      var frag = document.createDocumentFragment();
      def.nodes.forEach(function (n) { var r = renderNode(n, vals); if (r) frag.appendChild(r); });
      host.replaceChildren(frag);
      if (id) {
        var again = host.querySelector('#' + CSS.escape(id));
        if (again) {
          again.focus();
          if (sel) { try { again.setSelectionRange(sel[0], sel[1]); } catch (e) { /* not a text field */ } }
        }
      }
    }
    inst.setState = function (patch) {
      var next = typeof patch === 'function' ? patch(inst.state, inst.props) : patch;
      inst.state = Object.assign({}, inst.state, next);
      render();
    };
    inst.forceUpdate = render;
    render();
    if (typeof inst.componentDidMount === 'function') inst.componentDidMount();
    return inst;
  }

  window.DC = { mount: mount, title: function (name) { return getDef(name).title; } };
})();
