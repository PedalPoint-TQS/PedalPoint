/** A token shaped like the backend's JWT, with the given roles (the signature is not checked by the UI). */
export function fakeJwt(roles: string[]): string {
  const encode = (value: unknown) =>
    btoa(JSON.stringify(value)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode({ sub: 'someone@ua.pt', roles })}.signature`;
}
