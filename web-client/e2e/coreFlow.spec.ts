import { expect, test, type APIRequestContext } from '@playwright/test';

const MAILPIT = 'http://localhost:8025';
const SEED_EVENT_ID = '11111111-1111-1111-1111-111111111001';
const SEED_ORGANIZER = 'organizer@qeue.local';
const SEED_PASSWORD = 'LocalDevPassword1!';
const PASSWORD = 'core-flow-password-1234';
const TICKET_CODE = /^[A-Z2-7]{16}$/;
const VERIFY_LINK = /http:\/\/localhost:3000\/verify#token=[^\s"<]+/;

interface MailpitSearch {
  messages: { ID: string }[];
}

interface MailpitMessage {
  Text: string;
}

/** The verification link from the newest email Mailpit holds for `email`, or an empty string while none has come. */
async function verificationLink(request: APIRequestContext, email: string): Promise<string> {
  const search = await request.get(`${MAILPIT}/api/v1/search`, { params: { query: `to:${email}` } });
  const { messages } = await search.json() as MailpitSearch;
  const newest = messages.at(0);

  if (!newest) {
    return '';
  }

  const message = await request.get(`${MAILPIT}/api/v1/message/${newest.ID}`);
  const { Text } = await message.json() as MailpitMessage;
  return VERIFY_LINK.exec(Text)?.[0] ?? '';
}

test('attendeeSignsUpRegistersAndIsCheckedIn (PLT27)', async ({ page, browser, request }) => {
  const email = `core-flow-${Date.now()}@example.com`;

  await page.goto('/signup');
  await page.getByLabel('Full name').fill('Core Flow');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page).toHaveURL(/\/check-email/);

  await expect.poll(() => verificationLink(request, email), { timeout: 30_000 }).not.toBe('');
  await page.goto(await verificationLink(request, email));
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Confirm my email' }).click();
  await expect(page.getByText('Email confirmed')).toBeVisible();

  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/events$/);

  await page.goto(`/events/${SEED_EVENT_ID}`);
  await page.getByRole('link', { name: 'Register for this event' }).click();
  await page.getByRole('button', { name: 'Confirm registration' }).click();
  await expect(page.getByText("You're registered!")).toBeVisible();

  await page.goto('/my/registrations');
  await page.getByRole('button', { name: 'Ticket' }).click();
  const ticket = page.getByRole('textbox', { name: 'Ticket code' });
  await expect(ticket).toHaveValue(TICKET_CODE);
  const ticketCode = await ticket.inputValue();

  const organizerContext = await browser.newContext();
  const organizerPage = await organizerContext.newPage();
  await organizerPage.goto('/login');
  await organizerPage.getByLabel('Email').fill(SEED_ORGANIZER);
  await organizerPage.getByLabel('Password').fill(SEED_PASSWORD);
  await organizerPage.getByRole('button', { name: 'Sign in' }).click();
  await expect(organizerPage).toHaveURL(/\/organizer$/);
  await organizerPage.goto(`/organizer/events/${SEED_EVENT_ID}/check-in`);
  await organizerPage.getByRole('textbox', { name: 'Ticket code' }).fill(ticketCode);
  await organizerPage.getByRole('button', { name: 'Check in' }).click();
  await expect(organizerPage.getByRole('status').filter({ hasText: 'Checked in successfully' })).toBeVisible();
  await organizerContext.close();
});
