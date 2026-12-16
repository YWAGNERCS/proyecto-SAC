// Prueba privada por Wi-Fi: la dirección se toma del navegador, sin fijar una IP.
const origen = window.location.origin;
export const environment = {
  apiBaseUrl: origen + '/api',
  keycloak: {
    issuer: origen + '/realms/bomerp',
    clientId: 'bomerp-frontend',
    redirectUri: origen + '/auth/callback',
    postLogoutRedirectUri: origen + '/',
  },
};
