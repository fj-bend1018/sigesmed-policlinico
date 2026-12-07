export const environment = {
  production: false,
  // Angular's dev-server proxy forwards /api to localhost:8081 so the browser
  // stays same-origin and the production CSP does not need local API origins.
  apiBaseUrl: '/api/v1'
};
