export const environment = {
  production: true,
  // Render Static Site rewrites /api/* to the backend's public HTTPS URL.
  // Keeping the browser request same-origin preserves the session and CSRF cookies.
  apiBaseUrl: '/api/v1'
};
