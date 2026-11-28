import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { MailCheck } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { Link, Navigate } from 'react-router';
import { z } from 'zod';
import { useAuthConfig } from '@/auth/useAuthConfig';
import { FullPageLoader } from '@/app/pages';
import { Button } from '@/components/ui/Button';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input } from '@/components/ui/Input';
import { api, ApiError } from '@/lib/api';
import { formatDuration } from '@/lib/format';
import { useSingleFlight } from '@/lib/utils';
import { AuthLayout } from './AuthLayout';

const schema = z.object({
  email: z.string().trim().min(1, 'Enter your email.').pipe(z.email('Enter a valid email.')),
});

type Values = z.infer<typeof schema>;

export function ForgotPasswordPage() {
  const config = useAuthConfig();
  const [sent, setSent] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { email: '' } });

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    try {
      await api.post('/api/auth/forgot-password', values);
      setSent(true);
    } catch (error) {
      setFormError(
        error instanceof ApiError && error.code === 'RATE_LIMITED' && error.retryAfterSeconds
          ? `Too many requests. Try again in ${formatDuration(error.retryAfterSeconds)}.`
          : error instanceof Error
            ? error.message
            : 'Something went wrong. Try again.',
      );
    }
  });

  if (config.isPending) return <FullPageLoader />;
  if (!config.data?.passwordResetByEmail) return <Navigate to="/login" replace />;

  if (sent) {
    return (
      <AuthLayout title="Check your email">
        <div className="flex flex-col gap-4" role="status">
          <span className="flex size-10 items-center justify-center rounded-lg bg-accent-soft text-accent-soft-text">
            <MailCheck aria-hidden="true" className="size-5" />
          </span>
          <p className="text-base text-text-muted">
            If an account exists for that email, we have sent a link to reset the password. The link can be used
            once and expires after a short time.
          </p>
          <Button asChild variant="secondary" className="w-full">
            <Link to="/login">Back to sign in</Link>
          </Button>
        </div>
      </AuthLayout>
    );
  }

  return (
    <AuthLayout title="Reset your password" description="Enter your work email and we will send you a reset link.">
      {formError && (
        <Alert tone="danger" className="mb-5">
          {formError}
        </Alert>
      )}
      <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        <FormField label="Email" error={form.formState.errors.email?.message} required>
          <Input type="email" autoComplete="email" autoFocus {...form.register('email')} />
        </FormField>
        <Button type="submit" size="lg" className="mt-2 w-full" loading={form.formState.isSubmitting}>
          Send reset link
        </Button>
      </form>
      <p className="mt-5 text-center text-sm">
        <Link to="/login" className="font-medium text-accent-text hover:underline">
          Back to sign in
        </Link>
      </p>
    </AuthLayout>
  );
}
