/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

/* Load the locally bundled MathJax renderer only on pages containing mathematical notation. */
(() => {
  "use strict";

  const loaderScript = document.currentScript;
  const rendererUrl = new URL("../vendor/mathjax/tex-svg-full.js", loaderScript.src).href;
  let rendererPromise;
  let renderQueue = Promise.resolve();

  window.MathJax = {
    tex: {
      inlineMath: [["\\(", "\\)"]],
      displayMath: [["\\[", "\\]"]],
      processEscapes: true
    },
    options: {
      ignoreHtmlClass: ".*|",
      processHtmlClass: "arithmatex"
    },
    svg: {
      fontCache: "local"
    },
    startup: {
      typeset: false
    }
  };

  function loadRenderer() {
    if (rendererPromise) {
      return rendererPromise;
    }
    rendererPromise = new Promise((resolve, reject) => {
      const rendererScript = document.createElement("script");
      rendererScript.src = rendererUrl;
      rendererScript.onload = () => window.MathJax.startup.promise.then(resolve, reject);
      rendererScript.onerror = () => reject(new Error("The local MathJax renderer could not be loaded."));
      document.head.appendChild(rendererScript);
    });
    return rendererPromise;
  }

  function typesetPage() {
    const content = document.querySelector(".md-content");
    if (!content || !content.querySelector(".arithmatex")) {
      return;
    }
    renderQueue = renderQueue
      .then(loadRenderer)
      .then(() => {
        if (content.isConnected) {
          return window.MathJax.typesetPromise([content]);
        }
        return undefined;
      })
      .catch((error) => console.error("Mathematical notation could not be rendered.", error));
  }

  if (typeof document$ !== "undefined") {
    document$.subscribe(typesetPage);
  } else if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", typesetPage, { once: true });
  } else {
    typesetPage();
  }
})();
