// The theme before the page is first drawn. index.html starts in Light, the default; this classic
// script, which runs before the stylesheet is applied, reads the theme saved in this browser so that
// someone on Dark never sees a light page while main.js starts. main.js's applyTheme() decides after
// that (an account's settings may differ); this only spares the flash. The CSP allows no inline
// script, which is why it is a file.
(function () {
  var pref = 'LIGHT';
  try {
    var read = function (key) { return JSON.parse(localStorage.getItem('la:v1:' + key) || 'null'); };
    var user = read('session') || read('tokens'); // the second for someone signed in by email
    var profile = read(user && user.id != null ? 'user:' + user.id : 'guest');
    if (profile && profile.settings && typeof profile.settings.theme === 'string') pref = profile.settings.theme;
  } catch (e) {
    // No storage (a private window, say): the default stands.
  }
  var dark = pref === 'DARK' || (pref === 'SYSTEM' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  if (dark) {
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', '#0A1710');
  }
})();
