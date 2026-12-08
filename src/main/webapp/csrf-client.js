/* Keeps the session-bound CSRF token in memory and attaches it to mutations. */
(function (root) {
  let tokenPromise = null;
  const firstSegment = root.location.pathname.split("/").filter(Boolean)[0] || "";
  const contextPath = firstSegment && !firstSegment.endsWith(".html")
    ? "/" + firstSegment
    : "";

  async function loadToken() {
    const response = await fetch(contextPath + "/api/csrf", {
      method: "GET",
      credentials: "same-origin",
      cache: "no-store",
      headers: { Accept: "application/json" },
    });
    const body = await response.json().catch(() => ({}));
    if (!response.ok || typeof body.token !== "string") {
      throw new Error("Không thể khởi tạo phiên bảo mật. Vui lòng tải lại trang.");
    }
    return body.token;
  }

  root.CsrfClient = {
    async token() {
      if (!tokenPromise) {
        tokenPromise = loadToken().catch((error) => {
          tokenPromise = null;
          throw error;
        });
      }
      return tokenPromise;
    },
    async refresh() {
      tokenPromise = null;
      return this.token();
    },
  };
})(window);
