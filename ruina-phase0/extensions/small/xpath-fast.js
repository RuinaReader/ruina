// Replaces two slow spots of the xpath library: finding doubles and putting nodes in document order.
// The library compares two nodes by walking over all their siblings, so its time grows with the square of the document's size.
(function (P, slowArray, slowFirst) {
  P.add = function (n) {
    if (!this.seen || this.seen.size !== this.nodes.length) this.seen = new Set(this.nodes);
    if (this.seen.has(n)) return;
    this.seen.add(n); this.tree = null; this.nodes.push(n); this.size += 1;
  };
  // The nodes in document order, or null when only the library can tell
  function ordered(nodes) {
    var places = new Map(), root = null, keys = [];
    function place(parent, n, attribute) {
      var m = places.get(parent), i = 0;
      if (!m) {
        places.set(parent, m = new Map());
        for (var a = parent.attributes, k = 0; a && k < a.length; k++) m.set(a.item(k), k - a.length);
        for (var c = parent.firstChild; c; c = c.nextSibling) m.set(c, i++);
      }
      return m.get(n);
    }
    for (var i = 0; i < nodes.length; i++) {
      var n = nodes[i], path = [], p;
      if (typeof n.nodeType !== 'number') return null;           // the library's own namespace nodes
      while ((p = n.nodeType === 2 ? n.ownerElement : n.parentNode)) {
        var at = place(p, n);
        if (at === undefined) return null;
        path.push(at); n = p;
      }
      if (root && root !== n) return null;
      root = n; keys.push([path.reverse(), nodes[i]]);
    }
    keys.sort(function (x, y) {
      var a = x[0], b = y[0], l = Math.min(a.length, b.length);
      for (var i = 0; i < l; i++) if (a[i] !== b[i]) return a[i] - b[i];
      return a.length - b.length;
    });
    return keys.map(function (k) { return k[1] });
  }
  P.toArray = function () {
    if (this.nodes.length < 2) return this.nodes.slice();
    return ordered(this.nodes) || slowArray.call(this);
  };
  P.first = function () {
    if (this.nodes.length < 2) return this.nodes[0] || null;
    var a = ordered(this.nodes);
    return a ? a[0] : slowFirst.call(this);
  };
})(XNodeSet.prototype, XNodeSet.prototype.toArray, XNodeSet.prototype.first);
