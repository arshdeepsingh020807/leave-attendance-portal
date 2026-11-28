import { Monitor, Moon, Sun, type LucideIcon } from 'lucide-react';
import { Card } from '@/components/ui/Card';
import { useTheme, type ThemeChoice } from '@/lib/theme';
import { cn } from '@/lib/utils';

const options: { value: ThemeChoice; label: string; description: string; icon: LucideIcon }[] = [
  { value: 'light', label: 'Light', description: 'Bright surfaces for well-lit rooms.', icon: Sun },
  { value: 'dark', label: 'Dark', description: 'Dim surfaces that are easier on the eyes at night.', icon: Moon },
  { value: 'system', label: 'System', description: 'Follows your device setting.', icon: Monitor },
];

export function AppearancePage() {
  const { choice, setChoice } = useTheme();
  return (
    <Card title="Theme" description="Choose how LeaveDesk looks on this device." className="max-w-3xl">
      <fieldset>
        <legend className="sr-only">Theme</legend>
        <div className="grid gap-3 sm:grid-cols-3">
          {options.map(({ value, label, description, icon: Icon }) => (
            <label
              key={value}
              className={cn(
                'flex cursor-pointer items-start gap-3 rounded-lg border p-4 transition-colors has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-focus',
                choice === value ? 'border-accent bg-accent-soft' : 'border-border hover:bg-hover',
              )}
            >
              <input
                type="radio"
                name="theme"
                value={value}
                checked={choice === value}
                onChange={() => setChoice(value)}
                className="sr-only"
              />
              <Icon
                aria-hidden="true"
                className={cn('mt-0.5 size-4 shrink-0', choice === value ? 'text-accent-soft-text' : 'text-text-muted')}
              />
              <span>
                <span className={cn('block text-base font-medium', choice === value ? 'text-accent-soft-text' : 'text-text')}>
                  {label}
                </span>
                <span className={cn('block text-sm', choice === value ? 'text-accent-soft-text' : 'text-text-muted')}>
                  {description}
                </span>
              </span>
            </label>
          ))}
        </div>
      </fieldset>
    </Card>
  );
}
