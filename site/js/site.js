// Portuguese / English switch for every page of the marketing site.
// Loaded in <head> so the saved language applies before the page paints.
// Text in both languages is in the page (.t-pt / .t-en); this only flips which one shows,
// plus the attributes that can't hold two spans: title, alt, aria-label and the privacy link.
(function () {
  var KEY = 'squadcall-lang';
  var html = document.documentElement;

  function saved() {
    var q = new URLSearchParams(location.search).get('lang');
    if (q === 'en' || q === 'pt') return q;
    try { return localStorage.getItem(KEY) === 'en' ? 'en' : 'pt'; } catch (e) { return 'pt'; }
  }

  function apply(lang) {
    var en = lang === 'en';
    html.lang = en ? 'en' : 'pt-PT';
    html.classList.toggle('lang-en', en);
    html.classList.toggle('lang-pt', !en);
    var title = html.getAttribute(en ? 'data-title-en' : 'data-title-pt');
    if (title) document.title = title;
    if (!document.body) return;
    document.querySelectorAll('[data-alt-pt]').forEach(function (el) {
      el.alt = el.getAttribute(en ? 'data-alt-en' : 'data-alt-pt');
    });
    document.querySelectorAll('[data-label-pt]').forEach(function (el) {
      el.setAttribute('aria-label', el.getAttribute(en ? 'data-label-en' : 'data-label-pt'));
    });
    document.querySelectorAll('a.privacy-link').forEach(function (a) {
      a.href = en ? 'https://legal.squadcallapp.com/privacy' : 'https://legal.squadcallapp.com/pt/privacy';
    });
  }

  var lang = saved();
  apply(lang);

  document.addEventListener('DOMContentLoaded', function () {
    apply(lang);
    document.querySelectorAll('.lang-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        lang = lang === 'en' ? 'pt' : 'en';
        try { localStorage.setItem(KEY, lang); } catch (e) {}
        apply(lang);
      });
    });
  });
})();
