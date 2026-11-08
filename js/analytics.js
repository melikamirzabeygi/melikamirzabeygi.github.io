/* Visitor statistics (GoatCounter, free).
   Your statistics page: https://melikamirzabeygi.goatcounter.com
   If you registered GoatCounter with a different code, change the word below. */
(function () {
  var CODE = "melikamirzabeygi";
  // do not count your own visits while testing on your computer
  if (location.protocol === "file:" || /^(localhost|127\.0\.0\.1)$/.test(location.hostname)) return;
  var s = document.createElement("script");
  s.async = true;
  s.src = "https://gc.zgo.at/count.js";
  s.setAttribute("data-goatcounter", "https://" + CODE + ".goatcounter.com/count");
  document.head.appendChild(s);
})();
