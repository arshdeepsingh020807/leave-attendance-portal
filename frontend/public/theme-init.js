// Applies the saved or system theme before first paint so the page never flashes the wrong colours.
(function () {
  var choice = 'system';
  try {
    choice = localStorage.getItem('leavedesk.theme') || 'system';
  } catch {
    // Storage can be blocked; fall back to the system preference.
  }
  var dark = choice === 'dark' || (choice !== 'light' && window.matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
})();
