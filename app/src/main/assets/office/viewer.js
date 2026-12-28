(function () {
    "use strict";

    function notifyReady() {
        try {
            if (window.Android && typeof window.Android.onRendered === "function") {
                window.Android.onRendered();
            }
        } catch (e) { /* ignore */ }
    }

    function notifyError(message) {
        try {
            if (window.Android && typeof window.Android.onError === "function") {
                window.Android.onError(String(message || "Unable to render document"));
            }
        } catch (e) { /* ignore */ }
    }

    window.onerror = function (message) {
        notifyError(message);
        return false;
    };

    window.addEventListener("unhandledrejection", function (event) {
        var reason = event && event.reason;
        notifyError(reason && reason.message ? reason.message : reason);
    });

    function queryType() {
        try {
            var t = new URLSearchParams(window.location.search).get("type") || "";
            if (t === "xls") return "xlsx";
            return t;
        } catch (e) {
            return "";
        }
    }

    function escapeHtml(value) {
        return String(value)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;");
    }

    function reportLayout(type) {
        // Diagnostics only: surfaces horizontal-overflow regressions in logcat.
        var doc = document.documentElement;
        var scrollW = Math.max(doc.scrollWidth, document.body ? document.body.scrollWidth : 0);
        var clientW = doc.clientWidth;
        console.log(
            "DOCZIS_RENDER_OK type=" + type +
            " scrollW=" + scrollW +
            " clientW=" + clientW +
            " overflowX=" + (scrollW > clientW + 1)
        );
    }

    function renderDocx(buffer, container) {
        container.innerHTML = "";
        document.documentElement.classList.add("docx-mode");
        document.body.classList.add("docx-mode");
        if (!window.docx || typeof window.docx.renderAsync !== "function") {
            throw new Error("DOCX renderer not available");
        }
        return window.docx.renderAsync(buffer, container, null, {
            inWrapper: true,
            ignoreWidth: false,
            ignoreHeight: false,
            breakPages: true,
            renderHeaders: true,
            renderFooters: true,
            renderFootnotes: true,
            renderEndnotes: true,
            useBase64URL: true,
            debug: false
        }).then(function (result) {
            setupDocxPages(container);
            return result;
        });
    }

    var docxWrapper = null;
    var docxScaler = null;
    var docxFitTimer = null;

    /**
     * Lays the rendered pages out as A4 sheets and scales them to the viewport
     * width. Pages keep the document's own margins; only the visual size is
     * scaled, so line breaks and page content stay exactly as Word laid them
     * out. Pinch-to-zoom is handled by the WebView itself.
     */
    function setupDocxPages(container) {
        docxWrapper = container.querySelector(".docx-wrapper");
        if (!docxWrapper) {
            return;
        }
        var pages = docxWrapper.querySelectorAll("section.docx");
        for (var i = 0; i < pages.length; i++) {
            var page = pages[i];
            var width = parseFloat(page.style.width) || 0;
            var height = parseFloat(page.style.minHeight) || 0;
            if (width > 0 && height > 0 && width > height) {
                page.classList.add("docx-landscape");
            }
        }
        paginateDocxPages(docxWrapper);
        docxScaler = document.createElement("div");
        docxScaler.className = "docx-scaler";
        container.appendChild(docxScaler);
        docxScaler.appendChild(docxWrapper);
        fitDocxPages();
        // Embedded images can finish decoding after the first layout pass, and
        // decoded images can change block heights, so paginate once more after
        // the page has settled.
        setTimeout(settleDocxPages, 250);
        setTimeout(settleDocxPages, 900);
    }

    function settleDocxPages() {
        if (!docxWrapper) {
            return;
        }
        paginateDocxPages(docxWrapper);
        fitDocxPages();
    }

    /**
     * docx-preview only honours explicit page breaks, so a long document would
     * otherwise render as one very tall sheet. Word itself lays the same
     * content out across several pages, so split each overflowing section at
     * block boundaries until every sheet fits its A4 content box.
     *
     * Only visual layout is changed; text, styles, headers, footers and notes
     * keep their original markup.
     */
    function paginateDocxPages(wrapper) {
        var pages = Array.prototype.slice.call(
            wrapper.querySelectorAll("section.docx")
        );
        for (var i = 0; i < pages.length; i++) {
            paginateDocxSection(pages[i]);
        }
    }

    function paginateDocxSection(section) {
        var article = null;
        for (var c = section.firstElementChild; c; c = c.nextElementSibling) {
            if (c.tagName === "ARTICLE") {
                article = c;
                break;
            }
        }
        if (!article || !article.children.length) {
            return;
        }

        var cs = window.getComputedStyle(section);
        var minHeight = parseFloat(cs.minHeight);
        var padTop = parseFloat(cs.paddingTop) || 0;
        var padBottom = parseFloat(cs.paddingBottom) || 0;
        if (!(minHeight > 0)) {
            return;
        }
        var usable = minHeight - padTop - padBottom;
        // Keep a sensible minimum so the splitter never runs away on odd
        // documents with huge top/bottom margins.
        if (usable < 120) {
            return;
        }

        var blocks = Array.prototype.slice.call(article.children);
        if (blocks.length < 2) {
            return;
        }

        var used = article.offsetHeight;
        // Fast path: the section already fits. offsetHeight (not scrollHeight)
        // is used because floating images overflow their line boxes without
        // actually extending the page layout.
        if (used <= usable + 1) {
            return;
        }

        var groups = [];
        var current = [];
        var cursor = 0;
        var prevMargin = 0;

        for (var i = 0; i < blocks.length; i++) {
            var block = blocks[i];
            var style = window.getComputedStyle(block);
            var marginTop = parseFloat(style.marginTop) || 0;
            var marginBottom = parseFloat(style.marginBottom) || 0;
            var height = block.offsetHeight;
            var gap = current.length
                ? Math.max(prevMargin, marginTop)
                : marginTop;

            if (current.length && cursor + gap + height > usable + 0.5) {
                groups.push(current);
                current = [];
                cursor = 0;
                gap = marginTop;
            }

            cursor += gap + height;
            prevMargin = marginBottom;
            current.push(block);
        }
        if (current.length) {
            groups.push(current);
        }

        if (groups.length < 2) {
            return;
        }

        // Keep the original section as page one and rebuild the rest from its
        // shell, so page size, margins and background stay identical.
        var children = Array.prototype.slice.call(section.children);
        var notes = [];
        for (var e = 0; e < children.length; e++) {
            var child = children[e];
            if (child !== article && child.tagName === "OL") {
                notes.push(child);
            }
        }

        for (var n = article.children.length - 1; n >= 0; n--) {
            article.removeChild(article.children[n]);
        }
        for (var g = 0; g < groups[0].length; g++) {
            article.appendChild(groups[0][g]);
        }

        var parent = section.parentNode;
        var insertRef = section.nextSibling;
        var lastPage = section;

        for (var p = 1; p < groups.length; p++) {
            var page = section.cloneNode(false);
            for (var k = 0; k < children.length; k++) {
                var source = children[k];
                if (source === article) {
                    var newArticle = article.cloneNode(false);
                    for (var q = 0; q < groups[p].length; q++) {
                        newArticle.appendChild(groups[p][q]);
                    }
                    page.appendChild(newArticle);
                } else if (notes.indexOf(source) === -1) {
                    page.appendChild(source.cloneNode(true));
                }
            }
            parent.insertBefore(page, insertRef);
            lastPage = page;
        }

        // Footnotes/endnotes belong to the end of the section.
        for (var z = 0; z < notes.length; z++) {
            lastPage.appendChild(notes[z]);
        }
    }

    function fitDocxPages() {
        if (!docxWrapper || !docxScaler) {
            return;
        }
        var pages = docxWrapper.querySelectorAll("section.docx");
        if (!pages.length) {
            return;
        }
        var pageWidth = 0;
        for (var i = 0; i < pages.length; i++) {
            pageWidth = Math.max(pageWidth, pages[i].offsetWidth);
        }
        if (!pageWidth) {
            return;
        }
        var available = Math.max(
            (document.documentElement.clientWidth || window.innerWidth) - 20,
            200
        );
        var scale = Math.min(1, available / pageWidth);
        docxWrapper.style.width = pageWidth + "px";
        docxWrapper.style.transform = "scale(" + scale + ")";
        docxScaler.style.width = Math.round(pageWidth * scale) + "px";
        docxScaler.style.height = Math.round(docxWrapper.offsetHeight * scale) + "px";
    }

    function onDocxResize() {
        clearTimeout(docxFitTimer);
        docxFitTimer = setTimeout(fitDocxPages, 120);
    }

    function renderXlsx(buffer, container) {
        if (!window.XLSX) {
            throw new Error("Spreadsheet renderer not available");
        }
        var workbook = window.XLSX.read(new Uint8Array(buffer), { type: "array" });
        if (!workbook || !workbook.SheetNames || workbook.SheetNames.length === 0) {
            throw new Error("No sheets found in workbook");
        }
        var html = "";
        workbook.SheetNames.forEach(function (name) {
            var sheet = workbook.Sheets[name];
            if (!sheet) {
                return;
            }
            html += '<div class="sheet"><h3>' + escapeHtml(name) + "</h3>" +
                window.XLSX.utils.sheet_to_html(sheet) + "</div>";
        });
        container.innerHTML = html || '<div class="status">Empty workbook</div>';
        return Promise.resolve();
    }

    var pptxModulePromise = null;
    var pptxViewer = null;
    var pptxControls = null;
    var slideshowActive = false;
    var suppressTapUntil = 0;
    var pptxResizeTimer = null;
    var touchStartX = 0;
    var touchStartY = 0;

    function loadPptxModule() {
        if (!pptxModulePromise) {
            pptxModulePromise = import("./pptx-renderer.browser.es.js");
        }
        return pptxModulePromise;
    }

    function renderPptx(buffer, container) {
        container.innerHTML = "";
        return loadPptxModule().then(function (mod) {
            var Viewer = mod && (mod.PptxViewer || (mod.default && mod.default.PptxViewer));
            if (!Viewer) {
                throw new Error("PPTX renderer not available");
            }
            pptxViewer = new Viewer(container, { fitMode: "contain" });
            return pptxViewer.open(buffer, { renderMode: "slide" }).then(function () {
                setupPptxControls(container);
            });
        });
    }

    function setupPptxControls(container) {
        if (!pptxViewer) {
            return;
        }

        var bar = document.createElement("div");
        bar.className = "pptx-controls";

        var prev = document.createElement("button");
        prev.type = "button";
        prev.className = "pptx-btn";
        prev.textContent = "\u2039 Prev";

        var counter = document.createElement("span");
        counter.className = "pptx-counter";

        var next = document.createElement("button");
        next.type = "button";
        next.className = "pptx-btn";
        next.textContent = "Next \u203A";

        var play = document.createElement("button");
        play.type = "button";
        play.className = "pptx-btn pptx-play";
        play.textContent = "\u25B6 Slideshow";

        var exit = document.createElement("button");
        exit.type = "button";
        exit.className = "pptx-exit";
        exit.setAttribute("aria-label", "Exit slideshow");
        exit.textContent = "\u2715";

        var hint = document.createElement("div");
        hint.className = "pptx-hint";
        hint.textContent = "Tap to continue \u2022 swipe for previous";

        bar.appendChild(prev);
        bar.appendChild(counter);
        bar.appendChild(next);
        bar.appendChild(play);
        container.appendChild(bar);
        container.appendChild(exit);
        container.appendChild(hint);

        pptxControls = {
            bar: bar,
            prev: prev,
            next: next,
            counter: counter,
            play: play,
            exit: exit,
            hint: hint
        };

        prev.addEventListener("click", function (event) {
            event.stopPropagation();
            showPrevSlide();
        });
        next.addEventListener("click", function (event) {
            event.stopPropagation();
            showNextSlide();
        });
        play.addEventListener("click", function (event) {
            event.stopPropagation();
            enterSlideshow();
        });
        exit.addEventListener("click", function (event) {
            event.stopPropagation();
            exitSlideshow();
        });

        container.addEventListener("click", onPptxTap);
        container.addEventListener("touchstart", onPptxTouchStart, { passive: true });
        container.addEventListener("touchend", onPptxTouchEnd, { passive: true });
        document.addEventListener("keydown", onPptxKey);
        window.addEventListener("resize", onPptxResize);

        // renderSingleSlide() rebuilds the container on every navigation, so
        // the overlay is re-attached once each render finishes. Slide-mode
        // navigation only emits `sliderendered` (and emits it before the new
        // slide is appended), hence the deferred re-attach.
        pptxViewer.addEventListener("rendercomplete", function () {
            ensurePptxOverlay(container);
            updatePptxControls();
            fitSlideshowSlide();
        });
        pptxViewer.addEventListener("sliderendered", function () {
            setTimeout(function () {
                ensurePptxOverlay(container);
                updatePptxControls();
                fitSlideshowSlide();
            }, 0);
        });
        pptxViewer.addEventListener("slidechange", function () {
            updatePptxControls();
        });

        ensurePptxOverlay(container);
        updatePptxControls();
    }

    function ensurePptxOverlay(container) {
        if (!pptxControls) {
            return;
        }
        var wrap = container.firstElementChild;
        if (wrap && wrap !== pptxControls.bar) {
            wrap.classList.add("pptx-slide-wrap");
        }
        if (!container.contains(pptxControls.bar)) {
            container.appendChild(pptxControls.bar);
            container.appendChild(pptxControls.exit);
            container.appendChild(pptxControls.hint);
        }
    }

    function updatePptxControls() {
        if (!pptxViewer || !pptxControls) {
            return;
        }
        var total = pptxViewer.slideCount;
        var current = Math.min(pptxViewer.currentSlideIndex + 1, total);
        pptxControls.counter.textContent = total ? current + " / " + total : "0 / 0";
        pptxControls.prev.disabled = current <= 1;
        pptxControls.next.disabled = total === 0 || current >= total;
        pptxControls.play.disabled = total === 0;
    }

    function showNextSlide() {
        if (!pptxViewer) {
            return;
        }
        if (pptxViewer.currentSlideIndex >= pptxViewer.slideCount - 1) {
            return;
        }
        pptxViewer.goToSlide(pptxViewer.currentSlideIndex + 1);
        updatePptxControls();
    }

    function showPrevSlide() {
        if (!pptxViewer) {
            return;
        }
        if (pptxViewer.currentSlideIndex <= 0) {
            return;
        }
        pptxViewer.goToSlide(pptxViewer.currentSlideIndex - 1);
        updatePptxControls();
    }

    function onPptxTap(event) {
        if (!slideshowActive || Date.now() < suppressTapUntil) {
            return;
        }
        var target = event.target;
        if (target && target.closest && target.closest(".pptx-controls, .pptx-exit")) {
            return;
        }
        while (target && target !== event.currentTarget) {
            var name = target.tagName;
            if (name === "BUTTON" || name === "A" || name === "INPUT") {
                return;
            }
            target = target.parentNode;
        }
        showNextSlide();
    }

    function onPptxKey(event) {
        if (!slideshowActive) {
            return;
        }
        if (event.key === "ArrowRight" || event.key === " " ||
            event.key === "PageDown" || event.key === "Enter") {
            event.preventDefault();
            showNextSlide();
        } else if (event.key === "ArrowLeft" || event.key === "PageUp") {
            event.preventDefault();
            showPrevSlide();
        } else if (event.key === "Escape") {
            exitSlideshow();
        }
    }

    function onPptxTouchStart(event) {
        if (!slideshowActive || !event.touches || !event.touches.length) {
            return;
        }
        touchStartX = event.touches[0].clientX;
        touchStartY = event.touches[0].clientY;
    }

    function onPptxTouchEnd(event) {
        if (!slideshowActive || !event.changedTouches || !event.changedTouches.length) {
            return;
        }
        var dx = event.changedTouches[0].clientX - touchStartX;
        var dy = event.changedTouches[0].clientY - touchStartY;
        if (Math.abs(dx) < 50 || Math.abs(dx) < Math.abs(dy)) {
            return;
        }
        suppressTapUntil = Date.now() + 350;
        if (dx < 0) {
            showNextSlide();
        } else {
            showPrevSlide();
        }
    }

    function notifyAndroid(method) {
        try {
            if (window.Android && typeof window.Android[method] === "function") {
                window.Android[method]();
            }
        } catch (e) { /* ignore */ }
    }

    function enterSlideshow() {
        if (!pptxViewer || slideshowActive) {
            return;
        }
        slideshowActive = true;
        document.body.classList.add("pptx-slideshow");
        if (pptxControls) {
            pptxControls.hint.classList.add("show");
            setTimeout(function () {
                if (pptxControls) {
                    pptxControls.hint.classList.remove("show");
                }
            }, 1800);
        }
        notifyAndroid("onSlideshowStarted");
        refitPptxSoon();
    }

    function exitSlideshow() {
        if (!slideshowActive) {
            return;
        }
        slideshowActive = false;
        document.body.classList.remove("pptx-slideshow");
        if (pptxControls) {
            pptxControls.hint.classList.remove("show");
        }
        notifyAndroid("onSlideshowEnded");
        refitPptxSoon();
    }

    function refitPptxSoon() {
        requestAnimationFrame(function () {
            requestAnimationFrame(function () {
                if (pptxViewer) {
                    pptxViewer.goToSlide(pptxViewer.currentSlideIndex);
                }
                fitSlideshowSlide();
            });
        });
        setTimeout(function () {
            if (pptxViewer) {
                pptxViewer.goToSlide(pptxViewer.currentSlideIndex);
            }
            fitSlideshowSlide();
        }, 300);
    }

    function onPptxResize() {
        clearTimeout(pptxResizeTimer);
        pptxResizeTimer = setTimeout(fitSlideshowSlide, 120);
    }

    /**
     * The renderer fits slides to the viewport width. In a landscape
     * slideshow that can be taller than the screen, so scale the slide down
     * to fit the available height while keeping it centred.
     */
    function fitSlideshowSlide() {
        if (!pptxControls) {
            return;
        }
        var wrap = document.querySelector("#container > .pptx-slide-wrap");
        if (!wrap) {
            return;
        }
        if (!slideshowActive) {
            wrap.style.transform = "";
            wrap.style.transformOrigin = "";
            return;
        }
        var width = wrap.offsetWidth;
        var height = wrap.offsetHeight;
        if (!width || !height) {
            return;
        }
        var availableHeight = Math.max(window.innerHeight - 104, 120);
        var availableWidth = Math.max(window.innerWidth - 24, 120);
        var scale = Math.min(1, availableHeight / height, availableWidth / width);
        wrap.style.transformOrigin = "center center";
        wrap.style.transform = scale < 0.999 ? "scale(" + scale + ")" : "";
    }

    window.DoczisPptx = {
        enterSlideshow: enterSlideshow,
        exitSlideshow: exitSlideshow,
        isSlideshow: function () {
            return slideshowActive;
        }
    };

    function boot() {
        var container = document.getElementById("container");
        var type = queryType();

        if (["docx", "pptx", "xlsx"].indexOf(type) === -1) {
            notifyError("Unsupported document type");
            return;
        }

        window.addEventListener("resize", onDocxResize);
        window.addEventListener("orientationchange", onDocxResize);

        fetch("/doc/file", { cache: "no-store" })
            .then(function (response) {
                if (!response.ok) {
                    throw new Error("Could not read file (HTTP " + response.status + ")");
                }
                return response.arrayBuffer();
            })
            .then(function (buffer) {
                if (buffer.byteLength === 0) {
                    throw new Error("File is empty");
                }
                if (type === "docx") {
                    return renderDocx(buffer, container);
                }
                if (type === "xlsx") {
                    return renderXlsx(buffer, container);
                }
                return renderPptx(buffer, container);
            })
            .then(function () {
                reportLayout(type);
                notifyReady();
            })
            .catch(function (error) {
                var msg = error && error.message ? error.message : error;
                console.error("DOCZIS_RENDER_ERR " + msg);
                notifyError(msg);
            });
    }

    if (document.readyState === "loading") {
        window.addEventListener("DOMContentLoaded", boot);
    } else {
        boot();
    }
})();
