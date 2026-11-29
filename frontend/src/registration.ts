// Client-side checks for registration. They mirror the backend (RegisterRequest and UserService):
// the backend still validates, these only save a round trip and give a clearer message.

/** Same rule as the backend: one local part without spaces or @, and exactly the ua.pt domain. */
const UA_EMAIL = /^[^@\s]+@ua\.pt$/;
export const PASSWORD_MIN_LENGTH = 8;
export const PASSWORD_MAX_LENGTH = 72;

export const MISSING_FIELDS = 'Enter your email and password';
export const MISSING_PROFILE = 'Choose whether you are a student or staff';
export const NOT_UA_EMAIL = 'Use your @ua.pt email address';
export const PASSWORD_LENGTH = `The password must have between ${PASSWORD_MIN_LENGTH} and ${PASSWORD_MAX_LENGTH} characters`;

/** The backend ignores case and surrounding spaces in the email. */
export function normalizeEmail(email: string): string {
  return email.trim().toLowerCase();
}

/** Returns the message for the first problem found, or null when the form can be sent. */
export function checkRegistration(email: string, password: string, profile: string): string | null {
  if (normalizeEmail(email) === '' || password === '') return MISSING_FIELDS;
  if (!UA_EMAIL.test(normalizeEmail(email))) return NOT_UA_EMAIL;
  if (password.length < PASSWORD_MIN_LENGTH || password.length > PASSWORD_MAX_LENGTH) {
    return PASSWORD_LENGTH;
  }
  if (profile === '') return MISSING_PROFILE;
  return null;
}
