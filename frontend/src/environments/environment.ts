const devBackendPort = typeof window !== 'undefined' && window.location.port === '4202' ? '8082' : '8081';

export const environment = {
  production: false,
  apiBaseUrl: `http://localhost:${devBackendPort}/api/v1`
};
