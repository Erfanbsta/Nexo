import 'package:flutter/material.dart';

/// Displays the exact Nexo logo artwork supplied in the repository asset.
class NexoLogo extends StatelessWidget {
  final double size;
  const NexoLogo({super.key, this.size = 54});

  @override
  Widget build(BuildContext context) => SizedBox(
        width: size,
        height: size,
        child: Image.asset(
          'assets/images/nexo_logo.png',
          width: size,
          height: size,
          fit: BoxFit.contain,
          filterQuality: FilterQuality.high,
        ),
      );
}
