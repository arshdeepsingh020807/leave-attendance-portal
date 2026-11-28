import { createContext, use, useCallback, useMemo, useState, type ReactNode } from 'react';
import { CircleCheck, CircleX, X } from 'lucide-react';
import { Toast as RadixToast } from 'radix-ui';
import { cn } from '@/lib/utils';

interface ToastMessage {
  id: number;
  tone: 'success' | 'error';
  title: string;
  description?: string;
}

type ShowToast = (toast: Omit<ToastMessage, 'id'>) => void;

const ToastContext = createContext<ShowToast | null>(null);

let nextId = 1;

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastMessage[]>([]);
  const show = useCallback<ShowToast>((toast) => setToasts((list) => [...list, { ...toast, id: nextId++ }]), []);
  const remove = (id: number) => setToasts((list) => list.filter((toast) => toast.id !== id));

  return (
    <ToastContext value={show}>
      <RadixToast.Provider swipeDirection="right" duration={5000} label="Notification">
        {children}
        {toasts.map((toast) => {
          const Icon = toast.tone === 'success' ? CircleCheck : CircleX;
          return (
            <RadixToast.Root
              key={toast.id}
              type={toast.tone === 'error' ? 'foreground' : 'background'}
              onOpenChange={(open) => !open && remove(toast.id)}
              className="flex items-start gap-3 rounded-lg border border-border bg-surface p-3.5 shadow-2 animate-pop-in data-[swipe=end]:hidden"
            >
              <Icon
                aria-hidden="true"
                className={cn('mt-0.5 size-4 shrink-0', toast.tone === 'success' ? 'text-success' : 'text-danger')}
              />
              <div className="min-w-0 flex-1">
                <RadixToast.Title className="text-base font-medium text-text">{toast.title}</RadixToast.Title>
                {toast.description && (
                  <RadixToast.Description className="mt-0.5 text-sm text-text-muted">
                    {toast.description}
                  </RadixToast.Description>
                )}
              </div>
              <RadixToast.Close
                aria-label="Dismiss"
                className="-m-1 inline-flex size-6 shrink-0 items-center justify-center rounded-md text-text-muted hover:bg-hover hover:text-text"
              >
                <X aria-hidden="true" className="size-4" />
              </RadixToast.Close>
            </RadixToast.Root>
          );
        })}
        <RadixToast.Viewport className="fixed right-0 bottom-0 z-[60] flex w-full max-w-sm flex-col gap-2 p-4 outline-none" />
      </RadixToast.Provider>
    </ToastContext>
  );
}

export function useToast() {
  const show = use(ToastContext);
  if (!show) throw new Error('useToast must be used inside ToastProvider');
  return useMemo(
    () => ({
      success: (title: string, description?: string) => show({ tone: 'success', title, description }),
      error: (title: string, description?: string) => show({ tone: 'error', title, description }),
    }),
    [show],
  );
}
