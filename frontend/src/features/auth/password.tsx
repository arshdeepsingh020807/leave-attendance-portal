import { Check, Circle } from 'lucide-react';
import { z } from 'zod';
import { cn } from '@/lib/utils';

interface Rule {
  id: string;
  label: string;
  met: boolean;
}

const CLASSES = [/[a-z]/, /[A-Z]/, /\d/, /[^A-Za-z0-9]/];

function emailName(email: string | undefined): string | undefined {
  const name = email?.split('@')[0]?.toLowerCase();
  return name && name.length >= 3 ? name : undefined;
}

/** Client-side preview of the server's password policy; the server remains the authority. */
function passwordRules(password: string, email?: string): Rule[] {
  const name = emailName(email);
  const rules: Rule[] = [
    { id: 'length', label: 'At least 12 characters', met: password.length >= 12 },
    {
      id: 'classes',
      label: 'At least three of: lowercase letter, uppercase letter, number, symbol',
      met: CLASSES.filter((pattern) => pattern.test(password)).length >= 3,
    },
  ];
  if (name) {
    rules.push({
      id: 'email',
      label: 'Does not contain the name part of your email address',
      met: password.length > 0 && !password.toLowerCase().includes(name),
    });
  }
  return rules;
}

export const newPasswordFields = {
  newPassword: z.string().min(1, 'Enter a new password.'),
  confirmPassword: z.string().min(1, 'Confirm the new password.'),
};

/** Zod refinement for the policy preview and the confirmation match; use with `newPasswordFields`. */
export function checkNewPassword(email?: string) {
  return (values: { newPassword: string; confirmPassword: string }, context: z.RefinementCtx) => {
    if (values.newPassword && passwordRules(values.newPassword, email).some((rule) => !rule.met)) {
      context.addIssue({ code: 'custom', path: ['newPassword'], message: 'The password does not meet all the rules.' });
    }
    if (values.confirmPassword && values.confirmPassword !== values.newPassword) {
      context.addIssue({ code: 'custom', path: ['confirmPassword'], message: 'The passwords do not match.' });
    }
  };
}

export function PasswordRules({ password, email, id }: { password: string; email?: string; id?: string }) {
  return (
    <ul id={id} className="flex flex-col gap-1 text-sm">
      {passwordRules(password, email).map((rule) => {
        const Icon = rule.met ? Check : Circle;
        return (
          <li key={rule.id} className={cn('flex items-start gap-2', rule.met ? 'text-success-text' : 'text-text-muted')}>
            <Icon aria-hidden="true" className={cn('mt-0.5 size-3.5 shrink-0', !rule.met && 'scale-75')} />
            <span>
              {rule.label}
              <span className="sr-only">{rule.met ? ' (met)' : ' (not met yet)'}</span>
            </span>
          </li>
        );
      })}
      {!emailName(email) && (
        <li className="flex items-start gap-2 text-text-muted">
          <Circle aria-hidden="true" className="mt-0.5 size-3.5 shrink-0 scale-75" />
          Must not contain the name part of your email address
        </li>
      )}
    </ul>
  );
}
