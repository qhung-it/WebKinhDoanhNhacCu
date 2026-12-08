(function () {
  const form = document.getElementById("emailCodeForm");
  const inputs = Array.from(document.querySelectorAll(".email-code-input"));
  const message = document.getElementById("emailCodeMessage");
  const submitButton = document.getElementById("verifyCodeButton");
  const loginLink = document.getElementById("backToLogin");
  const pathParts = location.pathname.split("/").filter(Boolean);
  const firstSegment = pathParts[0] || "";
  const contextPath = firstSegment && !firstSegment.endsWith(".html")
    ? "/" + firstSegment
    : "";
  let submitting = false;

  async function verifyCode() {
    const code = inputs.map((input) => input.value).join("");
    if (code.length !== 6 || submitting) return;
    submitting = true;
    submitButton.disabled = true;
    message.textContent = "Đang xác nhận mã…";

    try {
      const csrfToken = await window.CsrfClient.token();
      const response = await fetch(contextPath + "/api/account/verify", {
        method: "POST",
        credentials: "same-origin",
        headers: {
          "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8",
          "X-CSRF-Token": csrfToken,
        },
        body: new URLSearchParams({ code }),
      });
      const body = await response.json().catch(() => ({}));
      if (!response.ok) {
        throw new Error(body.message || body.error || "Không xác nhận được mã. Hãy thử lại.");
      }
      message.textContent = body.message || "Email đã được xác nhận. Bạn có thể đăng nhập.";
      form.hidden = true;
      loginLink.hidden = false;
    } catch (error) {
      message.textContent = error.message;
      inputs.forEach((input) => { input.value = ""; });
      inputs[0].focus();
      submitting = false;
      submitButton.disabled = false;
    }
  }

  inputs.forEach((input, index) => {
    input.addEventListener("input", () => {
      const digits = input.value.replace(/\D/g, "").slice(0, 6);
      if (digits.length > 1) {
        digits.split("").forEach((digit, digitIndex) => {
          if (inputs[digitIndex]) inputs[digitIndex].value = digit;
        });
        inputs[Math.min(digits.length, inputs.length) - 1].focus();
        return;
      }
      input.value = digits;
      if (digits && index < inputs.length - 1) inputs[index + 1].focus();
    });
    input.addEventListener("keydown", (event) => {
      if (event.key === "Backspace" && !input.value && index > 0) inputs[index - 1].focus();
    });
    input.addEventListener("paste", (event) => {
      const digits = (event.clipboardData.getData("text") || "").replace(/\D/g, "").slice(0, 6);
      if (!digits) return;
      event.preventDefault();
      digits.split("").forEach((digit, digitIndex) => { inputs[digitIndex].value = digit; });
      inputs[Math.min(digits.length, inputs.length) - 1].focus();
    });
  });

  form.addEventListener("submit", (event) => {
    event.preventDefault();
    verifyCode();
  });
  inputs[0].focus();
})();
