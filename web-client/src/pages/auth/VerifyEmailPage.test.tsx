import { act, configure, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const INVALID_LINK = 'This link is invalid or has expired.';
const WRONG_PASSWORD = 'Wrong password.';
const PASSWORD = 'MyOwnPassword15!';

describe('verify email', () => {
  afterEach(() => configure({ reactStrictMode: false }));

  it('verifyPagePostsTokenOnce (AUTH29)', async () => {
    const sent: unknown[] = [];

    let answer: (reply: { status: number }) => void = () => {};

    mockApi({
      'POST /api/auth/verify': (body) => {
        sent.push(body);
        return new Promise((resolve) => {
          answer = resolve;
        });
      },
    });
    const user = userEvent.setup();
    renderApp('/verify#token=link-token');

    const confirm = await screen.findByRole('button', { name: 'Confirm my email' });
    expect(sent).toEqual([]);

    await user.type(screen.getByLabelText('Password'), PASSWORD);
    await user.click(confirm);
    await user.click(confirm);
    answer({ status: 204 });

    expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
    expect(sent).toEqual([{ token: 'link-token', password: PASSWORD }]);
    expect(screen.queryByRole('button', { name: 'Confirm my email' })).not.toBeInTheDocument();
  });

  it('verifyPageWithoutTokenShowsInvalidLink (AUTH29)', async () => {
    renderApp('/verify');

    expect(await screen.findByText(INVALID_LINK)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Confirm my email' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Get a new link' })).toBeInTheDocument();
  });

  it('shows the server message when the link was used or expired (AUTH29)', async () => {
    mockApi({
      'POST /api/auth/verify': () => ({ status: 400, body: { title: 'Bad Request', status: 400, detail: INVALID_LINK } }),
    });
    const user = userEvent.setup();
    renderApp('/verify#token=old-token');

    await user.type(await screen.findByLabelText('Password'), PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Confirm my email' }));

    expect(await screen.findByText(INVALID_LINK)).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Confirm my email' })).not.toBeInTheDocument());
  });

  it('verifyPageShowsWrongPassword (AUTH37)', async () => {
    const replies = [
      { status: 400, body: { title: 'Bad Request', status: 400, detail: WRONG_PASSWORD } },
      { status: 204 },
    ];
    mockApi({ 'POST /api/auth/verify': () => replies.shift() ?? { status: 500 } });
    const user = userEvent.setup();
    renderApp('/verify#token=link-token');

    const password = await screen.findByLabelText('Password');
    await user.type(password, 'NotMyPassword15!');
    await user.click(screen.getByRole('button', { name: 'Confirm my email' }));

    expect(await screen.findByText(WRONG_PASSWORD)).toBeInTheDocument();
    await user.clear(password);
    await user.type(password, PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Confirm my email' }));

    expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
  });

  it('verifyTokenLeavesTheAddressBar (AUTH29)', async () => {
    const sent: unknown[] = [];
    mockApi({
      'POST /api/auth/verify': (body) => {
        sent.push(body);
        return { status: 204 };
      },
    });
    configure({ reactStrictMode: true });
    const user = userEvent.setup();
    const router = renderApp('/verify#token=link-token');

    await waitFor(() => expect(router.state.location.hash).toBe(''));
    await user.type(screen.getByLabelText('Password'), PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Confirm my email' }));

    expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
    expect(sent).toEqual([{ token: 'link-token', password: PASSWORD }]);
  });

  it('secondVerifyLinkInTheSameTabUsesItsOwnToken (AUTH29)', async () => {
    const sent: unknown[] = [];
    const replies = [
      { status: 400, body: { title: 'Bad Request', status: 400, detail: INVALID_LINK } },
      { status: 204 },
    ];
    mockApi({
      'POST /api/auth/verify': (body) => {
        sent.push(body);
        return replies.shift() ?? { status: 500 };
      },
    });
    const user = userEvent.setup();
    const router = renderApp('/verify#token=old-token');
    await user.type(await screen.findByLabelText('Password'), PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Confirm my email' }));
    expect(await screen.findByText(INVALID_LINK)).toBeInTheDocument();

    await act(() => router.navigate('/verify#token=new-token'));

    await user.type(await screen.findByLabelText('Password'), PASSWORD);
    expect(screen.queryByText(INVALID_LINK)).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Confirm my email' }));

    expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
    expect(sent).toEqual([
      { token: 'old-token', password: PASSWORD },
      { token: 'new-token', password: PASSWORD },
    ]);
  });
});
