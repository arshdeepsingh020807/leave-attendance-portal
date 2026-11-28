import { useMemo, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { useForm, useWatch } from 'react-hook-form';
import { useNavigate } from 'react-router';
import { z } from 'zod';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { PasswordInput } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { checkNewPassword, newPasswordFields, PasswordRules } from '@/features/auth/password';

export function PasswordPage() {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useToast();
  const [formError, setFormError] = useState<string | null>(null);
  const schema = useMemo(
    () =>
      z
        .object({ currentPassword: z.string().min(1, 'Enter your current password.'), ...newPasswordFields })
        .superRefine(checkNewPassword(user.email)),
    [user.email],
  );
  type Values = z.infer<typeof schema>;

  const form = useForm<Values>({
    resolver: zodResolver(schema),
    mode: 'onTouched',
    defaultValues: { currentPassword: '', newPassword: '', confirmPassword: '' },
  });
  const { errors, isSubmitting } = form.formState;
  const newPassword = useWatch({ control: form.control, name: 'newPassword' });

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    try {
      await api.post('/api/auth/change-password', {
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      form.reset();
      toast.success('Password changed', 'You have been signed out on your other devices.');
      if (user.mustChangePassword) {
        await queryClient.invalidateQueries({ queryKey: queryKeys.me });
        void navigate('/', { replace: true });
      }
    } catch (error) {
      if (error instanceof ApiError && error.code === 'WRONG_PASSWORD') {
        form.setError('currentPassword', { type: 'server', message: error.message }, { shouldFocus: true });
      } else {
        setFormError(applyServerErrors(error, form.setError, ['currentPassword', 'newPassword']));
      }
    }
  });

  return (
    <Card title="Change password" description="Changing your password signs you out on every other device." className="max-w-xl">
      {user.mustChangePassword && (
        <Alert tone="warning" className="mb-5">
          You need to set a new password before you can continue.
        </Alert>
      )}
      {formError && (
        <Alert tone="danger" className="mb-5">
          {formError}
        </Alert>
      )}
      <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        <FormField label="Current password" error={errors.currentPassword?.message} required>
          <PasswordInput autoComplete="current-password" {...form.register('currentPassword')} />
        </FormField>
        <FormField
          label="New password"
          error={errors.newPassword?.message}
          required
          hint={<PasswordRules password={newPassword} email={user.email} />}
        >
          <PasswordInput autoComplete="new-password" {...form.register('newPassword')} />
        </FormField>
        <FormField label="Confirm new password" error={errors.confirmPassword?.message} required>
          <PasswordInput autoComplete="new-password" {...form.register('confirmPassword')} />
        </FormField>
        <div className="mt-2 flex justify-end">
          <Button type="submit" loading={isSubmitting}>
            Change password
          </Button>
        </div>
      </form>
    </Card>
  );
}
