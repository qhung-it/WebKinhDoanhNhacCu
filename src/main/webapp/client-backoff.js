/* Honors server Retry-After responses for same-origin API calls. */
(function (root) {
  const blockedUntil = new Map();
  const formStates = new WeakMap();

  function keyFor(url, method) {
    return method.toUpperCase() + ":" + new URL(url, root.location.href).pathname;
  }

  function secondsRemaining(key) {
    const until = blockedUntil.get(key);
    if (!until) return 0;
    const seconds = Math.ceil((until - Date.now()) / 1000);
    if (seconds <= 0) {
      blockedUntil.delete(key);
      return 0;
    }
    return seconds;
  }

  function waitMessage(seconds) {
    return "Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau " + seconds + " giây.";
  }

  function parseRetryAfter(value) {
    if (value && /^\d+$/.test(value.trim())) {
      return Math.max(1, Number(value.trim()));
    }
    const date = value ? Date.parse(value) : NaN;
    return Number.isFinite(date)
      ? Math.max(1, Math.ceil((date - Date.now()) / 1000))
      : 60;
  }

  function pauseForm(form, until) {
    if (!form) return;
    let state = formStates.get(form);
    if (!state) {
      const buttons = Array.from(
        form.querySelectorAll('button[type="submit"], button:not([type]), input[type="submit"]'),
      );
      state = {
        until,
        buttons: buttons.map((button) => ({
          button,
          wasDisabled: button.disabled,
          ariaDisabled: button.getAttribute("aria-disabled"),
        })),
        notice: null,
        timer: null,
      };
      state.notice = document.createElement("p");
      state.notice.setAttribute("role", "status");
      state.notice.setAttribute("aria-live", "polite");
      state.notice.style.cssText = "margin:10px 0 0;text-align:center;font-size:13px;color:#6b5ce7";
      const lastButton = buttons[buttons.length - 1];
      if (lastButton && lastButton.parentNode) {
        lastButton.insertAdjacentElement("afterend", state.notice);
      } else {
        form.appendChild(state.notice);
      }
      formStates.set(form, state);
    } else {
      state.until = Math.max(state.until, until);
      clearTimeout(state.timer);
    }

    state.buttons.forEach(({ button }) => {
      button.disabled = true;
      button.setAttribute("aria-disabled", "true");
    });

    const updateCountdown = () => {
      const remaining = Math.max(0, Math.ceil((state.until - Date.now()) / 1000));
      if (remaining > 0) {
        state.notice.textContent = "Bạn có thể thử lại sau " + remaining + " giây.";
        state.timer = setTimeout(updateCountdown, Math.min(1000, state.until - Date.now()));
        return;
      }
      state.buttons.forEach(({ button, wasDisabled, ariaDisabled }) => {
        button.disabled = wasDisabled;
        if (ariaDisabled == null) button.removeAttribute("aria-disabled");
        else button.setAttribute("aria-disabled", ariaDisabled);
      });
      state.notice.remove();
      formStates.delete(form);
    };
    updateCountdown();
  }

  root.ClientBackoff = {
    check(url, method, form) {
      const key = keyFor(url, method);
      const seconds = secondsRemaining(key);
      if (seconds > 0) {
        pauseForm(form, blockedUntil.get(key));
        return waitMessage(seconds);
      }
      return null;
    },
    activate(url, method, retryAfter, form) {
      const key = keyFor(url, method);
      const until = Date.now() + parseRetryAfter(retryAfter) * 1000;
      blockedUntil.set(key, Math.max(blockedUntil.get(key) || 0, until));
      const seconds = secondsRemaining(key);
      pauseForm(form, blockedUntil.get(key));
      return waitMessage(seconds);
    },
  };
})(window);
