// Source of the Auth0 post-login Action `add-roles-to-tokens`.
// Adds the claims the API reads. The namespace must match nmf.security.claim-namespace in api/application.yaml.
exports.onExecutePostLogin = async (event, api) => {
  const namespace = 'https://new-music-friday/';

  const roles = event.authorization?.roles ?? [];
  api.accessToken.setCustomClaim(`${namespace}roles`, roles);
  api.idToken.setCustomClaim(`${namespace}roles`, roles);
  if (event.user.email && event.user.email_verified) {
    api.accessToken.setCustomClaim(`${namespace}email`, event.user.email);
  }
  if (event.user.name) {
    api.accessToken.setCustomClaim(`${namespace}name`, event.user.name);
  }
};
