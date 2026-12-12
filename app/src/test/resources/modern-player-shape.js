var _yt_player = {}; (function(g) {
  var framework = {URL: function(value) {
    var params = new URL(value).searchParams;
    this.get = function(name) { return params.get(name); };
    this.set = function(name, value) { params.set(name, value); };
  }};
  var transform = function (url, signatureName = 'signature', signatureValue = '') {
    url = new framework.URL(url);
    url.set('alr', 'yes');
    if (signatureValue) url.set(signatureName, signatureValue.split('').reverse().join(''));
    var n = url.get('n');
    if (n) url.set('n', n.split('').reverse().join(''));
    return url;
  };
})(_yt_player);