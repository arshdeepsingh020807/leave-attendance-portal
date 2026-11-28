import { useState } from 'react';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Button, IconButton } from './Button';
import { Checkbox, Switch } from './Checkbox';
import { FormField } from './FormField';
import { DateInput, Input, PasswordInput, Textarea } from './Input';
import { Select } from './Select';

describe('Button', () => {
  it('[REQ-UI-05] disables itself and shows busy state while loading', async () => {
    const onClick = vi.fn();
    render(
      <Button loading onClick={onClick}>
        Save
      </Button>,
    );
    const button = screen.getByRole('button', { name: 'Save' });
    expect(button).toBeDisabled();
    expect(button).toHaveAttribute('aria-busy', 'true');
    await userEvent.click(button);
    expect(onClick).not.toHaveBeenCalled();
  });

  it('defaults to type="button" so it never submits a form by accident', () => {
    render(<Button>Cancel</Button>);
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveAttribute('type', 'button');
  });

  it('renders its child element when asChild is set', () => {
    render(
      <Button asChild variant="secondary">
        <a href="/x">Open</a>
      </Button>,
    );
    expect(screen.getByRole('link', { name: 'Open' })).toHaveClass('border');
  });

  it('[REQ-UI-08] icon buttons expose their aria-label as the accessible name', () => {
    render(<IconButton aria-label="Close dialog" icon={<svg aria-hidden="true" />} />);
    expect(screen.getByRole('button', { name: 'Close dialog' })).toBeInTheDocument();
  });
});

describe('FormField', () => {
  it('[REQ-UI-05] links label, hint and error to the control and marks it invalid', () => {
    render(
      <FormField label="Phone" hint="Include the country code." error="Enter a valid phone number." required>
        <Input />
      </FormField>,
    );
    const input = screen.getByRole('textbox', { name: /Phone/ });
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAttribute('aria-required', 'true');
    expect(input).toHaveAccessibleDescription('Enter a valid phone number. Include the country code.');
  });

  it('[REQ-UI-05] shows a visual required marker with screen-reader text', () => {
    render(
      <FormField label="Email" required>
        <Input />
      </FormField>,
    );
    expect(screen.getByText('*')).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getByRole('textbox', { name: 'Email (required)' })).toBeInTheDocument();
  });

  it('leaves optional valid fields without aria-invalid or a description', () => {
    render(
      <FormField label="Address">
        <Textarea />
      </FormField>,
    );
    const textarea = screen.getByRole('textbox', { name: 'Address' });
    expect(textarea).not.toHaveAttribute('aria-invalid');
    expect(textarea).not.toHaveAttribute('aria-describedby');
  });

  it('passes min and max to the native date input', () => {
    render(
      <FormField label="Start date">
        <DateInput min="2026-01-01" max="2026-12-31" />
      </FormField>,
    );
    const input = screen.getByLabelText('Start date');
    expect(input).toHaveAttribute('type', 'date');
    expect(input).toHaveAttribute('min', '2026-01-01');
    expect(input).toHaveAttribute('max', '2026-12-31');
  });

  it('toggles password visibility with a labelled, pressed-state button', async () => {
    render(
      <FormField label="Password">
        <PasswordInput />
      </FormField>,
    );
    const input = screen.getByLabelText('Password');
    expect(input).toHaveAttribute('type', 'password');
    await userEvent.click(screen.getByRole('button', { name: 'Show password' }));
    expect(input).toHaveAttribute('type', 'text');
    expect(screen.getByRole('button', { name: 'Hide password' })).toHaveAttribute('aria-pressed', 'true');
  });
});

describe('Select', () => {
  function Harness() {
    const [value, setValue] = useState<string>();
    return (
      <FormField label="Leave type" error={value ? undefined : 'Choose a leave type.'}>
        <Select
          value={value}
          onValueChange={setValue}
          placeholder="Choose…"
          options={[
            { value: 'CL', label: 'Casual leave' },
            { value: 'SL', label: 'Sick leave' },
          ]}
        />
      </FormField>
    );
  }

  it('[REQ-UI-08] is labelled by its field and selectable with the keyboard', async () => {
    const user = userEvent.setup();
    render(<Harness />);
    const trigger = screen.getByRole('combobox', { name: 'Leave type' });
    expect(trigger).toHaveAttribute('aria-invalid', 'true');
    expect(trigger).toHaveTextContent('Choose…');

    trigger.focus();
    await user.keyboard('{Enter}');
    await user.click(await screen.findByRole('option', { name: 'Sick leave' }));
    expect(trigger).toHaveTextContent('Sick leave');
    expect(trigger).not.toHaveAttribute('aria-invalid');
  });
});

describe('Checkbox and Switch', () => {
  it('toggle through their labels and report the new state', async () => {
    const onCheckbox = vi.fn();
    const onSwitch = vi.fn();
    render(
      <>
        <Checkbox label="Half day" description="Counts as 0.5 days" checked={false} onCheckedChange={onCheckbox} />
        <Switch label="Email alerts" checked onCheckedChange={onSwitch} />
      </>,
    );
    const checkbox = screen.getByRole('checkbox', { name: 'Half day' });
    expect(checkbox).toHaveAccessibleDescription('Counts as 0.5 days');
    await userEvent.click(screen.getByText('Half day'));
    expect(onCheckbox).toHaveBeenCalledWith(true);

    const toggle = screen.getByRole('switch', { name: 'Email alerts' });
    expect(toggle).toBeChecked();
    await userEvent.click(toggle);
    expect(onSwitch).toHaveBeenCalledWith(false);
  });
});
