import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router';
import { z } from 'zod';
import { useAuth } from '@/auth/AuthProvider';
import { useAuthConfig } from '@/auth/useAuthConfig';
import { Button } from '@/components/ui/Button';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input, PasswordInput } from '@/components/ui/Input';
import { ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { formatDuration } from '@/lib/format';
import { safeInternalPath, useSingleFlight } from '@/lib/utils';
import { AuthLayout } from './AuthLayout';

const schema = z.object({
  email: z.string().trim().min(1, 'Enter your email.').pipe(z.email('Enter a valid email.')),
  password: z.string().min(1, 'Enter your password.'),
});

type Values = z.infer<typeof schema>;

function signInError(error: unknown): string | null {
  if (!(error instanceof ApiError)) return 'Something went wrong. Try again.';
  if (error.code === 'INVALID_CREDENTIALS') return 'The email or password is incorrect.';
  if (error.code === 'RATE_LIMITED') {
    return error.retryAfterSeconds
      ? `Too many sign-in attempts. Try again in ${formatDuration(error.retryAfterSeconds)}.`
      : 'Too many sign-in attempts. Try again later.';
  }
  return null;
}

export function LoginPage() {
  const { user, signIn } = useAuth();
  const config = useAuthConfig();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const next = safeInternalPath(params.get('next')) ?? '/';
  const [formError, setFormError] = useState<string | null>(null);

  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { email: '', password: '' } });
  const { errors, isSubmitting } = form.formState;

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    try {
      await signIn(values.email, values.password);
      void navigate(next, { replace: true });
    } catch (error) {
      form.resetField('password', { keepError: false });
      setFormError(signInError(error) ?? applyServerErrors(error, form.setError, ['email', 'password']));
    }
  });

  if (user) return <Navigate to={next} replace />;

  const organisation = config.data?.organizationName;
  return (
    <AuthLayout
      title="Sign in"
      description={organisation ? `Use your ${organisation} work email and password.` : 'Use your work email and password.'}
    >
      {params.get('expired') === '1' && !formError && (
        <Alert tone="warning" className="mb-5">
          Your session has expired. Sign in again.
        </Alert>
      )}
      {formError && (
        <Alert tone="danger" className="mb-5">
          {formError}
        </Alert>
      )}
      <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        <FormField label="Email" error={errors.email?.message} required>
          <Input type="email" autoComplete="username" autoFocus {...form.register('email')} />
        </FormField>
        <FormField
          label="Password"
          error={errors.password?.message}
          required
          labelAction={
            config.data?.passwordResetByEmail && (
              <Link to="/forgot-password" className="text-sm font-medium text-accent-text hover:underline">
                Forgot password?
              </Link>
            )
          }
        >
          <PasswordInput autoComplete="current-password" {...form.register('password')} />
        </FormField>
        <Button type="submit" size="lg" className="mt-2 w-full" loading={isSubmitting}>
          Sign in
        </Button>
      </form>
      {config.data && !config.data.passwordResetByEmail && (
        <p className="mt-5 text-sm text-text-muted">Forgotten your password? Ask HR or an administrator for a reset link.</p>
      )}
    </AuthLayout>
  );
}
