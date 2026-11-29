import { useRef, useState, type ReactNode } from 'react';
import { X } from 'lucide-react';
import { AlertDialog, Dialog as RadixDialog } from 'radix-ui';
import { cn } from '@/lib/utils';
import { Button, IconButton } from './Button';
import { Alert } from './EmptyState';

const overlayClass = 'fixed inset-0 z-40 bg-overlay/50 animate-fade-in';

/**
 * Radix only returns focus to its own Trigger component. These dialogs are opened from ordinary buttons, so remember
 * whatever had focus when the dialog opened and restore it on close (WCAG 2.4.3).
 */
export function useReturnFocus() {
  const previous = useRef<HTMLElement | null>(null);
  return {
    onOpenAutoFocus: () => {
      previous.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    },
    onCloseAutoFocus: (event: Event) => {
      event.preventDefault();
      if (previous.current?.isConnected) previous.current.focus();
    },
  };
}

interface DialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: ReactNode;
  description?: ReactNode;
  children?: ReactNode;
  footer?: ReactNode;
  size?: 'sm' | 'md' | 'lg';
}

const widths = { sm: 'max-w-sm', md: 'max-w-lg', lg: 'max-w-2xl' };

function DialogHeader({ title, description }: { title: ReactNode; description?: ReactNode }) {
  return (
    <div className="min-w-0 flex-1">
      <RadixDialog.Title className="text-md font-semibold text-text">{title}</RadixDialog.Title>
      {description ? (
        <RadixDialog.Description className="mt-1 text-base text-text-muted">{description}</RadixDialog.Description>
      ) : null}
    </div>
  );
}

function CloseButton() {
  return (
    <RadixDialog.Close asChild>
      <IconButton aria-label="Close" size="sm" icon={<X aria-hidden="true" />} className="-mt-1 -mr-1" />
    </RadixDialog.Close>
  );
}

/** Modal dialog: traps focus, closes on Escape and returns focus to the trigger. */
export function Dialog({ open, onOpenChange, title, description, children, footer, size = 'md' }: DialogProps) {
  const focus = useReturnFocus();
  return (
    <RadixDialog.Root open={open} onOpenChange={onOpenChange}>
      <RadixDialog.Portal>
        <RadixDialog.Overlay className={overlayClass} />
        <RadixDialog.Content
          {...focus}
          {...(!description && { 'aria-describedby': undefined })}
          className={cn(
            'fixed top-1/2 left-1/2 z-50 flex max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] -translate-x-1/2 -translate-y-1/2 flex-col rounded-lg border border-border bg-surface shadow-2 animate-pop-in',
            widths[size],
          )}
        >
          <div className="flex items-start gap-4 px-5 pt-5 pb-3">
            <DialogHeader title={title} description={description} />
            <CloseButton />
          </div>
          {children && <div className="overflow-y-auto px-5 pb-5">{children}</div>}
          {footer && (
            <div className="flex flex-wrap justify-end gap-2 border-t border-border px-5 py-3">{footer}</div>
          )}
        </RadixDialog.Content>
      </RadixDialog.Portal>
    </RadixDialog.Root>
  );
}

interface DrawerProps extends Omit<DialogProps, 'size'> {
  side?: 'left' | 'right';
  /** Keeps the title for screen readers but hides it visually (for example the mobile navigation). */
  hideHeader?: boolean;
  className?: string;
}

/** Side sheet with the same focus and Escape behaviour as Dialog. */
export function Drawer({
  open,
  onOpenChange,
  title,
  description,
  children,
  footer,
  side = 'right',
  hideHeader = false,
  className,
}: DrawerProps) {
  const focus = useReturnFocus();
  return (
    <RadixDialog.Root open={open} onOpenChange={onOpenChange}>
      <RadixDialog.Portal>
        <RadixDialog.Overlay className={overlayClass} />
        <RadixDialog.Content
          {...focus}
          {...(!description && { 'aria-describedby': undefined })}
          className={cn(
            'fixed inset-y-0 z-50 flex w-[calc(100%-3rem)] max-w-md flex-col border-border bg-surface shadow-2',
            side === 'right' ? 'right-0 border-l animate-slide-in-right' : 'left-0 border-r animate-slide-in-left',
            className,
          )}
        >
          <div className={cn('flex items-start gap-4 border-b border-border px-5 py-4', hideHeader && 'sr-only')}>
            <DialogHeader title={title} description={description} />
            <CloseButton />
          </div>
          <div className="flex-1 overflow-y-auto">{children}</div>
          {footer && <div className="flex justify-end gap-2 border-t border-border px-5 py-3">{footer}</div>}
        </RadixDialog.Content>
      </RadixDialog.Portal>
    </RadixDialog.Root>
  );
}

interface ConfirmDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description: ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  tone?: 'danger' | 'primary';
  /** May return a promise; the dialog stays open with a spinner until it settles and shows the error if it fails. */
  onConfirm: () => unknown;
}

export function ConfirmDialog({
  open,
  onOpenChange,
  title,
  description,
  confirmLabel,
  cancelLabel = 'Cancel',
  tone = 'danger',
  onConfirm,
}: ConfirmDialogProps) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const focus = useReturnFocus();

  const changeOpen = (next: boolean) => {
    if (pending) return;
    setError(null);
    onOpenChange(next);
  };

  const confirm = async () => {
    if (pending) return;
    setPending(true);
    setError(null);
    try {
      await onConfirm();
      setPending(false);
      onOpenChange(false);
    } catch (failure) {
      setPending(false);
      setError(failure instanceof Error ? failure.message : 'The action could not be completed.');
    }
  };

  return (
    <AlertDialog.Root open={open} onOpenChange={changeOpen}>
      <AlertDialog.Portal>
        <AlertDialog.Overlay className={overlayClass} />
        <AlertDialog.Content
          {...focus}
          className="fixed top-1/2 left-1/2 z-50 w-[calc(100%-2rem)] max-w-md -translate-x-1/2 -translate-y-1/2 rounded-lg border border-border bg-surface p-5 shadow-2 animate-pop-in">
          <AlertDialog.Title className="text-md font-semibold text-text">{title}</AlertDialog.Title>
          <AlertDialog.Description className="mt-2 text-base text-text-muted">{description}</AlertDialog.Description>
          {error && (
            <Alert tone="danger" className="mt-4">
              {error}
            </Alert>
          )}
          <div className="mt-5 flex flex-wrap justify-end gap-2">
            <AlertDialog.Cancel asChild>
              <Button variant="secondary" disabled={pending}>
                {cancelLabel}
              </Button>
            </AlertDialog.Cancel>
            <Button variant={tone} loading={pending} onClick={() => void confirm()}>
              {confirmLabel}
            </Button>
          </div>
        </AlertDialog.Content>
      </AlertDialog.Portal>
    </AlertDialog.Root>
  );
}
