import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../theme/ios_tokens.dart';

class IosSection extends StatelessWidget {
  const IosSection({
    super.key,
    this.header,
    this.footer,
    required this.children,
  });

  final String? header;
  final String? footer;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 22),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (header != null)
            Padding(
              padding: const EdgeInsets.only(left: 32, right: 32, bottom: 8),
              child: Text(
                header!.toUpperCase(),
                style: const TextStyle(
                  color: iosSecondary,
                  fontSize: 13,
                  fontWeight: FontWeight.w500,
                  letterSpacing: .2,
                ),
              ),
            ),
          ClipRRect(
            borderRadius: BorderRadius.circular(12),
            child: ColoredBox(
              color: iosGroup,
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  for (var i = 0; i < children.length; i++) ...[
                    if (i > 0)
                      const Padding(
                        padding: EdgeInsets.only(left: 60),
                        child: Divider(height: .5, thickness: .5, color: iosSeparator),
                      ),
                    children[i],
                  ],
                ],
              ),
            ),
          ),
          if (footer != null)
            Padding(
              padding: const EdgeInsets.only(left: 32, right: 32, top: 8),
              child: Text(
                footer!,
                style: const TextStyle(
                  color: iosSecondary,
                  fontSize: 13,
                  height: 1.35,
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class IosTile extends StatelessWidget {
  const IosTile({
    super.key,
    this.icon,
    this.iconColor = iosBlue,
    this.leading,
    required this.title,
    this.subtitle,
    this.value,
    this.trailing,
    this.onTap,
    this.showChevron = true,
    this.enabled = true,
    this.minHeight = 52,
  });

  final IconData? icon;
  final Color iconColor;
  final Widget? leading;
  final String title;
  final String? subtitle;
  final String? value;
  final Widget? trailing;
  final VoidCallback? onTap;
  final bool showChevron;
  final bool enabled;
  final double minHeight;

  @override
  Widget build(BuildContext context) {
    final leadingWidget = leading ??
        (icon == null
            ? const SizedBox(width: 30, height: 30)
            : Container(
                width: 30,
                height: 30,
                decoration: BoxDecoration(
                  color: iconColor,
                  borderRadius: BorderRadius.circular(7),
                ),
                child: Icon(icon, color: Colors.white, size: 18),
              ));

    return Material(
      color: Colors.transparent,
      child: InkWell(
        onTap: enabled ? onTap : null,
        child: ConstrainedBox(
          constraints: BoxConstraints(minHeight: minHeight),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
            child: Row(
              children: [
                leadingWidget,
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: enabled ? iosLabel : iosSecondary,
                          fontSize: 17,
                          fontWeight: FontWeight.w400,
                        ),
                      ),
                      if (subtitle != null) ...[
                        const SizedBox(height: 2),
                        Text(
                          subtitle!,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            color: iosSecondary,
                            fontSize: 13,
                            height: 1.25,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                if (value != null) ...[
                  const SizedBox(width: 8),
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 140),
                    child: Text(
                      value!,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      textAlign: TextAlign.end,
                      style: const TextStyle(color: iosGray, fontSize: 15),
                    ),
                  ),
                ],
                if (trailing != null) ...[
                  const SizedBox(width: 8),
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 150),
                    child: trailing!,
                  ),
                ],
                if (showChevron && onTap != null) ...[
                  const SizedBox(width: 5),
                  const Icon(CupertinoIcons.chevron_right, color: iosGray, size: 16),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class IosSwitchTile extends StatelessWidget {
  const IosSwitchTile({
    super.key,
    this.icon,
    this.iconColor = iosBlue,
    this.leading,
    required this.title,
    this.subtitle,
    required this.value,
    required this.onChanged,
    this.enabled = true,
  });

  final IconData? icon;
  final Color iconColor;
  final Widget? leading;
  final String title;
  final String? subtitle;
  final bool value;
  final ValueChanged<bool>? onChanged;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    return IosTile(
      icon: icon,
      iconColor: iconColor,
      leading: leading,
      title: title,
      subtitle: subtitle,
      showChevron: false,
      enabled: enabled,
      trailing: CupertinoSwitch(
        value: value,
        activeTrackColor: iosGreen,
        onChanged: enabled ? onChanged : null,
      ),
      onTap: enabled && onChanged != null ? () => onChanged!(!value) : null,
    );
  }
}

class IosPage extends StatelessWidget {
  const IosPage({
    super.key,
    required this.title,
    required this.slivers,
    this.actions = const [],
    this.bottomPadding = 116,
    this.leading,
  });

  final String title;
  final List<Widget> slivers;
  final List<Widget> actions;
  final double bottomPadding;
  final Widget? leading;

  @override
  Widget build(BuildContext context) {
    final safeBottom = MediaQuery.paddingOf(context).bottom;
    final effectiveLeading = leading ??
        (Navigator.of(context).canPop()
            ? const CupertinoNavigationBarBackButton()
            : null);
    return Scaffold(
      backgroundColor: iosBackground,
      body: CustomScrollView(
        physics: const BouncingScrollPhysics(),
        slivers: [
          SliverAppBar.large(
            pinned: true,
            expandedHeight: 116,
            backgroundColor: iosBackground,
            surfaceTintColor: Colors.transparent,
            foregroundColor: iosLabel,
            leading: effectiveLeading,
            actions: actions,
            title: Text(
              title,
              style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600),
            ),
            flexibleSpace: FlexibleSpaceBar(
              titlePadding: const EdgeInsetsDirectional.only(start: 20, bottom: 16),
              title: Text(
                title,
                style: const TextStyle(
                  color: iosLabel,
                  fontSize: 34,
                  fontWeight: FontWeight.w700,
                  letterSpacing: -.7,
                ),
              ),
            ),
          ),
          ...slivers,
          SliverToBoxAdapter(child: SizedBox(height: bottomPadding + safeBottom)),
        ],
      ),
    );
  }
}
