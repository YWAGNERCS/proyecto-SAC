// Nube: frontend, API e identidad comparten un origen HTTPS detrás del proxy.
// No contiene contraseñas ni nombres de dominio fijados en el código.
const origen = window.location.origin;
export const environment = {
  apiBaseUrl: origen + '/api',
  keycloak: {
    issuer: origen + '/identidad/realms/bomerp',
    clientId: 'bomerp-frontend',
    redirectUri: origen + '/auth/callback',
    postLogoutRedirectUri: origen + '/',
  },
};
