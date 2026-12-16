
import 'package:flutter/material.dart';

class NexoLogo extends StatelessWidget {
  final double size;

  const NexoLogo({
    super.key,
    this.size = 54,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(size * 0.3),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF39A8FF),
            Color(0xFF1555D9),
            Color(0xFF092B70),
          ],
        ),
        boxShadow: [
          BoxShadow(
            color: const Color(0xFF168BFF).withValues(alpha: 0.3),
            blurRadius: 22,
            spreadRadius: 1,
          ),
        ],
      ),
      child: Center(
        child: Text(
          'N',
          style: TextStyle(
            color: Colors.white,
            fontSize: size * 0.62,
            fontWeight: FontWeight.w900,
            height: 1,
          ),
        ),
      ),
    );
  }
}
