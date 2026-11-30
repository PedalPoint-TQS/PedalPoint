import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { authHeader, mockApi, renderApp } from '../test/utils';

const HUBS = [
  { id: 1, name: 'Hub Crasto', capacity: 10 },
  { id: 2, name: 'Hub Santiago', capacity: 6 },
];

describe('Hubs page', () => {
  it('lists the hubs returned by the API, sending the token', async () => {
    const fetchMock = mockApi(() => ({ status: 200, body: HUBS }));
    renderApp('/hubs', 'jwt-123');

    const list = await screen.findByRole('list');
    const items = within(list).getAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(within(list).getByRole('link', { name: 'Hub Crasto' })).toHaveAttribute(
      'href',
      '/hubs/1',
    );
    expect(items[1]).toHaveTextContent('Hub Santiago');
    expect(items[1]).toHaveTextContent('capacity 6');
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/hubs');
    expect(authHeader(init)).toBe('Bearer jwt-123');
  });

  it('says when there are no hubs', async () => {
    mockApi(() => ({ status: 200, body: [] }));
    renderApp('/hubs', 'jwt-123');

    expect(await screen.findByText('There are no hubs yet.')).toBeInTheDocument();
  });

  it('shows an error when the hubs cannot be loaded', async () => {
    mockApi(() => ({ status: 500 }));
    renderApp('/hubs', 'jwt-123');

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load the hubs.');
  });

  it('opens a hub', async () => {
    mockApi((url) => ({ status: 200, body: url === '/api/hubs' ? HUBS : [] }));
    renderApp('/hubs', 'jwt-123');

    await userEvent.setup().click(await screen.findByRole('link', { name: 'Hub Santiago' }));

    expect(await screen.findByRole('heading', { name: 'Hub Santiago' })).toBeInTheDocument();
  });
});
