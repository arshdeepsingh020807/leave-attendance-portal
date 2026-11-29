import { useId, useRef, useState } from 'react';
import { Check, Copy, TriangleAlert } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { useToast } from '@/components/ui/Toast';
import { formatDateTime } from '@/lib/format';

interface OneTimeLinkProps {
  label: string;
  url: string;
  expiresAt: string;
  /** Who the link is for, used in the "shown once" warning. */
  recipient: string;
}

/** A secret link the server returns once: read-only, selectable, copyable, with its expiry and a clear warning. */
export function OneTimeLink({ label, url, expiresAt, recipient }: OneTimeLinkProps) {
  const toast = useToast();
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [copied, setCopied] = useState(false);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(url);
      setCopied(true);
      toast.success('Link copied', `Share it with ${recipient} through a private channel.`);
    } catch {
      input.current?.select();
      toast.error('Could not copy automatically', 'The link is selected. Press Ctrl+C or ⌘C to copy it.');
    }
  };

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-1.5">
        <label htmlFor={id} className="text-sm font-medium text-text">
          {label}
        </label>
        <div className="flex gap-2">
          <input
            id={id}
            ref={input}
            readOnly
            value={url}
            onFocus={(event) => event.target.select()}
            className="h-9 min-w-0 flex-1 rounded-md border border-border-strong bg-subtle px-3 font-mono text-sm text-text"
          />
          <Button variant="secondary" onClick={() => void copy()}>
            {copied ? <Check aria-hidden="true" /> : <Copy aria-hidden="true" />}
            {copied ? 'Copied' : 'Copy link'}
          </Button>
        </div>
      </div>
      <p className="text-sm text-text-muted">
        Expires <time dateTime={expiresAt}>{formatDateTime(expiresAt)}</time>. It works once.
      </p>
      <p role="note" className="flex items-start gap-2 rounded-md border border-warning/40 bg-warning-soft px-3 py-2.5 text-sm text-warning-text">
        <TriangleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
        <span>
          This link is shown only once. Copy it now and send it to {recipient} privately. If it is lost or expires, an
          administrator can issue a new one from Users &amp; access.
        </span>
      </p>
    </div>
  );
}
