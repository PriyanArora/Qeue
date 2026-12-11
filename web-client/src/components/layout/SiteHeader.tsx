import { useState } from 'react';
import { Link, NavLink, useLocation, useNavigate } from 'react-router';
import { LogOut, Menu } from 'lucide-react';
import { Avatar, AvatarFallback } from '@/components/ui/avatar';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
import {
  NavigationMenu,
  NavigationMenuItem,
  NavigationMenuLink,
  NavigationMenuList,
} from '@/components/ui/navigation-menu';
import { Separator } from '@/components/ui/separator';
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetTrigger } from '@/components/ui/sheet';
import { useAuth } from '@/lib/auth';
import { initials } from '@/lib/labels';
import { Logo } from '@/components/layout/Logo';
import { PATHS } from '@/paths';
import { cn } from 'cn';

export function SiteHeader() {
  const { isAuthenticated, isOrganizer, user, logout } = useAuth();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const [mobileOpen, setMobileOpen] = useState(false);

  const navItems: [string, string][] = [
    ['Browse events', PATHS.events],
    ...(isAuthenticated && !isOrganizer ? [['My tickets', PATHS.myRegistrations] as [string, string]] : []),
    ...(isOrganizer ? [['Organizer', PATHS.organizer] as [string, string]] : []),
  ];

  const handleLogout = () => {
    logout();
    setMobileOpen(false);
    void navigate(PATHS.home);
  };

  return (
    <header className="sticky top-0 z-40 border-b bg-background/80 backdrop-blur">
      <div className="mx-auto flex h-14 max-w-7xl items-center justify-between gap-4 px-4 sm:px-6 lg:px-8">
        <div className="flex items-center gap-6">
          <Logo />
          <NavigationMenu className="hidden md:flex">
            <NavigationMenuList>
              {navItems.map(([label, to]) => (
                <NavigationMenuItem key={to}>
                  <NavigationMenuLink active={pathname.startsWith(to)} render={<NavLink to={to} />}>{label}</NavigationMenuLink>
                </NavigationMenuItem>
              ))}
            </NavigationMenuList>
          </NavigationMenu>
        </div>

        <div className="hidden items-center gap-2 md:flex">
          {isAuthenticated && user ? (
            <DropdownMenu>
              <DropdownMenuTrigger render={<Button variant="ghost" size="sm" />}>
                <Avatar size="sm">
                  <AvatarFallback>{initials(user.displayName)}</AvatarFallback>
                </Avatar>
                <span className="max-w-32 truncate">{user.displayName}</span>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-60">
                <DropdownMenuGroup>
                  <DropdownMenuLabel className="flex flex-col gap-1">
                    <span className="truncate text-sm font-medium text-foreground">{user.displayName}</span>
                    <span className="truncate text-xs font-normal text-muted-foreground">{user.email}</span>
                    <Badge variant="secondary" className="mt-1">
                      {isOrganizer ? 'Organizer' : 'Attendee'}
                    </Badge>
                  </DropdownMenuLabel>
                </DropdownMenuGroup>
                <DropdownMenuSeparator />
                {navItems.map(([label, to]) => (
                  <DropdownMenuItem key={to} render={<Link to={to} />}>
                    {label}
                  </DropdownMenuItem>
                ))}
                <DropdownMenuSeparator />
                <DropdownMenuItem onClick={handleLogout}>
                  <LogOut />
                  Sign out
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          ) : (
            <>
              <Link to={PATHS.login} className={buttonVariants({ variant: 'ghost', size: 'sm' })}>
                Sign in
              </Link>
              <Link to={PATHS.signup} className={buttonVariants({ size: 'sm' })}>
                Get started
              </Link>
            </>
          )}
        </div>

        <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
          <SheetTrigger render={<Button variant="outline" size="icon-sm" className="md:hidden" aria-label="Open menu" />}>
            <Menu />
          </SheetTrigger>
          <SheetContent side="right">
            <SheetHeader>
              <SheetTitle>Menu</SheetTitle>
            </SheetHeader>
            <nav className="flex flex-col gap-1 px-4">
              {navItems.map(([label, to]) => (
                <NavLink
                  key={to}
                  to={to}
                  onClick={() => setMobileOpen(false)}
                  className={cn(buttonVariants({ variant: 'ghost' }), 'justify-start')}
                >
                  {label}
                </NavLink>
              ))}
            </nav>
            <Separator />
            <div className="flex flex-col gap-2 px-4">
              {isAuthenticated && user ? (
                <>
                  <div className="flex items-center gap-3">
                    <Avatar>
                      <AvatarFallback>{initials(user.displayName)}</AvatarFallback>
                    </Avatar>
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{user.displayName}</p>
                      <p className="truncate text-xs text-muted-foreground">{user.email}</p>
                    </div>
                  </div>
                  <Button variant="outline" onClick={handleLogout}>
                    <LogOut data-icon="inline-start" />
                    Sign out
                  </Button>
                </>
              ) : (
                <>
                  <Link to={PATHS.login} onClick={() => setMobileOpen(false)} className={buttonVariants({ variant: 'outline' })}>
                    Sign in
                  </Link>
                  <Link to={PATHS.signup} onClick={() => setMobileOpen(false)} className={buttonVariants()}>Get started</Link>
                </>
              )}
            </div>
          </SheetContent>
        </Sheet>
      </div>
    </header>
  );
}
