import { ChevronDown, LogOut, Monitor, Moon, Settings, Sun } from 'lucide-react';
import { useNavigate } from 'react-router';
import { useAuth, useCurrentUser } from '@/auth/AuthProvider';
import { primaryRoleLabel } from '@/auth/types';
import { Avatar } from '@/components/ui/Avatar';
import {
  Menu,
  MenuContent,
  MenuItem,
  MenuLabel,
  MenuRadioGroup,
  MenuRadioItem,
  MenuSeparator,
  MenuTrigger,
} from '@/components/ui/Menu';
import { useTheme, type ThemeChoice } from '@/lib/theme';

export function ProfileMenu() {
  const user = useCurrentUser();
  const { signOut } = useAuth();
  const { choice, setChoice } = useTheme();
  const navigate = useNavigate();
  const role = primaryRoleLabel(user.roles);

  return (
    <Menu>
      <MenuTrigger
        aria-label={`Account menu for ${user.displayName}`}
        className="flex h-9 items-center gap-2 rounded-md px-1 transition-colors hover:bg-hover md:pr-2"
      >
        <Avatar name={user.displayName} />
        <span className="hidden max-w-40 truncate text-base font-medium text-text md:block">{user.displayName}</span>
        <ChevronDown aria-hidden="true" className="hidden size-4 text-text-muted md:block" />
      </MenuTrigger>
      <MenuContent className="w-64">
        <div className="flex items-center gap-3 px-2.5 py-2">
          <Avatar name={user.displayName} size="lg" />
          <div className="min-w-0">
            <p className="truncate text-base font-medium text-text">{user.displayName}</p>
            <p className="truncate text-sm text-text-muted">{user.email}</p>
            <p className="mt-0.5 text-xs font-medium text-accent-text">{role}</p>
          </div>
        </div>
        <MenuSeparator />
        <MenuItem onSelect={() => void navigate('/account')}>
          <Settings aria-hidden="true" />
          Account settings
        </MenuItem>
        <MenuSeparator />
        <MenuLabel>Theme</MenuLabel>
        <MenuRadioGroup value={choice} onValueChange={(value) => setChoice(value as ThemeChoice)}>
          <MenuRadioItem value="light">
            <Sun aria-hidden="true" />
            Light
          </MenuRadioItem>
          <MenuRadioItem value="dark">
            <Moon aria-hidden="true" />
            Dark
          </MenuRadioItem>
          <MenuRadioItem value="system">
            <Monitor aria-hidden="true" />
            System
          </MenuRadioItem>
        </MenuRadioGroup>
        <MenuSeparator />
        <MenuItem onSelect={() => void signOut()}>
          <LogOut aria-hidden="true" />
          Sign out
        </MenuItem>
      </MenuContent>
    </Menu>
  );
}
