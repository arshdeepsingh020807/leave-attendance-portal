import { act, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { setSystemDark } from '@/test/media';
import { makeUser, renderApp, renderUi } from '@/test/utils';
import themeInit from '../../public/theme-init.js?raw';
import { useTheme } from './theme';

const theme = () => document.documentElement.dataset.theme;

function Probe() {
  const { choice, setChoice } = useTheme();
  return (
    <button type="button" onClick={() => setChoice('dark')}>
      {choice}
    </button>
  );
}

describe('theme', () => {
  it('[REQ-UI-01] follows the system preference by default, including live changes', () => {
    setSystemDark(true);
    renderUi(<Probe />);
    expect(screen.getByRole('button')).toHaveTextContent('system');
    expect(theme()).toBe('dark');
    act(() => setSystemDark(false));
    expect(theme()).toBe('light');
  });

  it('[REQ-UI-01] a saved choice wins over the system preference and is persisted', async () => {
    setSystemDark(true);
    window.localStorage.setItem('leavedesk.theme', 'light');
    renderUi(<Probe />);
    expect(theme()).toBe('light');
    await userEvent.click(screen.getByRole('button', { name: 'light' }));
    expect(theme()).toBe('dark');
    expect(window.localStorage.getItem('leavedesk.theme')).toBe('dark');
  });

  it('[REQ-UI-01] the pre-paint script applies the same rules before React loads', () => {
    // eslint-disable-next-line @typescript-eslint/no-implied-eval -- executes the real pre-paint script file
    const run = new Function(themeInit) as () => void;

    setSystemDark(true);
    run();
    expect(theme()).toBe('dark');
    window.localStorage.setItem('leavedesk.theme', 'light');
    run();
    expect(theme()).toBe('light');
  });

  it('[REQ-UI-01] the appearance page and profile menu switch the theme', async () => {
    const user = userEvent.setup();
    renderApp('/account/appearance', makeUser());
    await user.click(await screen.findByRole('radio', { name: /Dark/ }));
    expect(theme()).toBe('dark');

    await user.click(screen.getByRole('button', { name: 'Account menu for Priya Sharma' }));
    await user.click(await screen.findByRole('menuitemradio', { name: 'Light' }));
    expect(theme()).toBe('light');
    expect(screen.getByRole('radio', { name: /Light/ })).toBeChecked();
  });
});
