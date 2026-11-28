import { useState } from 'react';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderUi } from '@/test/utils';
import { Button } from './Button';
import { ConfirmDialog, Dialog, Drawer } from './Dialog';
import { Menu, MenuContent, MenuItem, MenuTrigger, Tooltip, TooltipProvider } from './Menu';
import { useToast } from './Toast';

function DialogHarness({ kind }: { kind: 'dialog' | 'drawer' }) {
  const [open, setOpen] = useState(false);
  const Component = kind === 'dialog' ? Dialog : Drawer;
  return (
    <>
      <Button onClick={() => setOpen(true)}>Open</Button>
      <Component open={open} onOpenChange={setOpen} title="Edit holiday" description="Change the date or name.">
        <input aria-label="Name" />
        <button type="button">Save</button>
      </Component>
    </>
  );
}

describe.each(['dialog', 'drawer'] as const)('%s', (kind) => {
  it('[REQ-UI-08] traps focus, closes on Escape and returns focus to the trigger', async () => {
    const user = userEvent.setup();
    render(<DialogHarness kind={kind} />);
    const trigger = screen.getByRole('button', { name: 'Open' });
    await user.click(trigger);

    const dialog = await screen.findByRole('dialog', { name: 'Edit holiday' });
    expect(dialog).toHaveAccessibleDescription('Change the date or name.');
    expect(dialog).toContainElement(document.activeElement as HTMLElement);

    for (let i = 0; i < 5; i += 1) {
      await user.tab();
      expect(dialog).toContainElement(document.activeElement as HTMLElement);
    }

    await user.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(trigger).toHaveFocus());
  });
});

function ConfirmHarness({ onConfirm }: { onConfirm: () => Promise<void> }) {
  const [open, setOpen] = useState(true);
  return (
    <ConfirmDialog
      open={open}
      onOpenChange={setOpen}
      title="Delete holiday?"
      description="Diwali will be removed from the calendar."
      confirmLabel="Delete holiday"
      onConfirm={onConfirm}
    />
  );
}

describe('ConfirmDialog', () => {
  it('[REQ-UI-05] waits for the async action, blocks closing meanwhile, then closes', async () => {
    const user = userEvent.setup();
    let finish: () => void = () => undefined;
    const onConfirm = vi.fn(() => new Promise<void>((resolve) => (finish = resolve)));
    render(<ConfirmHarness onConfirm={onConfirm} />);

    const dialog = screen.getByRole('alertdialog', { name: 'Delete holiday?' });
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus();

    const confirm = screen.getByRole('button', { name: 'Delete holiday' });
    await user.click(confirm);
    await user.click(confirm);
    expect(onConfirm).toHaveBeenCalledOnce();
    expect(confirm).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled();

    await user.keyboard('{Escape}');
    expect(dialog).toBeInTheDocument();

    await act(() => {
      finish();
      return Promise.resolve();
    });
    await waitFor(() => expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument());
  });

  it('[REQ-UI-05] keeps the dialog open and shows the error when the action fails', async () => {
    const user = userEvent.setup();
    render(<ConfirmHarness onConfirm={() => Promise.reject(new Error('This holiday is already in use.'))} />);
    await user.click(screen.getByRole('button', { name: 'Delete holiday' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('This holiday is already in use.');
    expect(screen.getByRole('alertdialog')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete holiday' })).toBeEnabled();
  });
});

describe('DropdownMenu and Tooltip', () => {
  it('opens the menu from the keyboard and runs the chosen item', async () => {
    const user = userEvent.setup();
    const onSelect = vi.fn();
    render(
      <Menu>
        <MenuTrigger asChild>
          <Button>Actions</Button>
        </MenuTrigger>
        <MenuContent>
          <MenuItem onSelect={onSelect}>Export</MenuItem>
        </MenuContent>
      </Menu>,
    );
    screen.getByRole('button', { name: 'Actions' }).focus();
    await user.keyboard('{Enter}');
    await user.keyboard('{ArrowDown}{Enter}');
    expect(onSelect).toHaveBeenCalledOnce();
  });

  it('[REQ-UI-08] shows the tooltip on keyboard focus', async () => {
    const user = userEvent.setup();
    render(
      <TooltipProvider delayDuration={0}>
        <Tooltip content="Approve request">
          <button type="button">Approve</button>
        </Tooltip>
      </TooltipProvider>,
    );
    await user.tab();
    expect(await screen.findByRole('tooltip')).toHaveTextContent('Approve request');
  });
});

describe('Toast', () => {
  function Notify() {
    const toast = useToast();
    return (
      <>
        <Button onClick={() => toast.success('Leave approved', 'Ravi has been notified.')}>Approve</Button>
        <Button onClick={() => toast.error('Could not save')}>Fail</Button>
      </>
    );
  }

  it('announces success and error messages and can be dismissed', async () => {
    const user = userEvent.setup();
    renderUi(<Notify />);
    await user.click(screen.getByRole('button', { name: 'Approve' }));
    await user.click(screen.getByRole('button', { name: 'Fail' }));
    expect(await screen.findByText('Leave approved')).toBeInTheDocument();
    expect(screen.getByText('Ravi has been notified.')).toBeInTheDocument();
    expect(screen.getByText('Could not save')).toBeInTheDocument();

    const [dismiss] = screen.getAllByRole('button', { name: 'Dismiss' });
    if (!dismiss) throw new Error('dismiss button missing');
    await user.click(dismiss);
    await waitFor(() => expect(screen.queryByText('Leave approved')).not.toBeInTheDocument());
  });
});
