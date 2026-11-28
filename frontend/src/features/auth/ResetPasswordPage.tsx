import { useState, type ReactNode } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { CircleCheck, LinkIcon, type LucideIcon } from 'lucide-react';
import { useForm, useWatch } from 'react-hook-form';
import { Link, useSearchParams } from 'react-router';
import { z } from 'zod';
import { useAuthConfig } from '@/auth/useAuthConfig';
import { Button } from '@/components/ui/Button';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { PasswordInput } from '@/components/ui/Input';
import { api, ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { useSingleFlight } from '@/lib/utils';
import { AuthLayout } from './AuthLayout';
import { checkNewPassword, newPasswordFields, PasswordRules } from './password';

const schema = z.object(newPasswordFields).superRefine(checkNewPassword());
type Values = z.infer<typeof schema>;

function Outcome({ title, icon: Icon, children }: { title: string; icon: LucideIcon; children: ReactNode }) {
  return (
    <AuthLayout title={title}>
      <div className="flex flex-col gap-4">
        <span className="flex size-10 items-center justify-center rounded-lg bg-accent-soft text-accent-soft-text">
          <Icon aria-hidden="true" className="size-5" />
        </span>
        {children}
      </div>
    </AuthLayout>
  );
}

/** Sets a new password from an emailed reset link or an administrator's account set-up link. */
export function ResetPasswordPage() {
  const [params] = useSearchParams();
  const token = params.get('token');
  const config = useAuthConfig();
  const [state, setState] = useState<'form' | 'done' | 'invalid'>(token ? 'form' : 'invalid');
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    mode: 'onTouched',
    defaultValues: { newPassword: '', confirmPassword: '' },
  });
  const { errors, isSubmitting } = form.formState;
  const newPassword = useWatch({ control: form.control, name: 'newPassword' });

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    try {
      await api.post('/api/auth/reset-password', { token, newPassword: values.newPassword });
      setState('done');
    } catch (error) {
      if (error instanceof ApiError && error.code === 'TOKEN_INVALID') setState('invalid');
      else setFormError(applyServerErrors(error, form.setError, ['newPassword']));
    }
  });

  if (state === 'done') {
    return (
      <Outcome title="Password set" icon={CircleCheck}>
        <p role="status" className="text-base text-text-muted">
          Your password has been set. Sign in with your new password.
        </p>
        <Button asChild className="w-full">
          <Link to="/login">Go to sign in</Link>
        </Button>
      </Outcome>
    );
  }

  if (state === 'invalid') {
    return (
      <Outcome title="This link cannot be used" icon={LinkIcon}>
        <p role="alert" className="text-base text-text-muted">
          This link is invalid or has expired. Reset links work only once and for a limited time.
          {config.data?.passwordResetByEmail
            ? ' Request a new link to continue.'
            : ' Ask HR or an administrator for a new link.'}
        </p>
        {config.data?.passwordResetByEmail && (
          <Button asChild className="w-full">
            <Link to="/forgot-password">Request a new link</Link>
          </Button>
        )}
        <Button asChild variant="secondary" className="w-full">
          <Link to="/login">Back to sign in</Link>
        </Button>
      </Outcome>
    );
  }

  return (
    <AuthLayout title="Set a new password" description="Choose a strong password that you do not use anywhere else.">
      {formError && (
        <Alert tone="danger" className="mb-5">
          {formError}
        </Alert>
      )}
      <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        <FormField
          label="New password"
          error={errors.newPassword?.message}
          required
          hint={<PasswordRules password={newPassword} />}
        >
          <PasswordInput autoComplete="new-password" autoFocus {...form.register('newPassword')} />
        </FormField>
        <FormField label="Confirm new password" error={errors.confirmPassword?.message} required>
          <PasswordInput autoComplete="new-password" {...form.register('confirmPassword')} />
        </FormField>
        <Button type="submit" size="lg" className="mt-2 w-full" loading={isSubmitting}>
          Set password
        </Button>
      </form>
    </AuthLayout>
  );
}
