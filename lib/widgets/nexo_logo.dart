import 'package:flutter/material.dart';

/// Nexo's ribbon-style N mark: turquoise-to-blue gradient on a transparent
/// canvas so it works on both white surfaces and the launcher background.
class NexoLogo extends StatelessWidget {
  final double size;
  const NexoLogo({super.key, this.size = 54});

  @override
  Widget build(BuildContext context) => SizedBox(
        width: size,
        height: size,
        child: CustomPaint(painter: _NexoLogoPainter()),
      );
}

class _NexoLogoPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / 100, size.height / 100);

    final paint = Paint()
      ..shader = const LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [Color(0xFF20D2E5), Color(0xFF1688F7), Color(0xFF174BE2)],
      ).createShader(const Rect.fromLTWH(12, 8, 78, 86))
      ..style = PaintingStyle.fill
      ..isAntiAlias = true;

    // Broad continuous ribbon silhouette matching the supplied N logo.
    final path = Path()
      ..moveTo(17, 9)
      ..cubicTo(25, 4, 34, 8, 41, 16)
      ..lineTo(70, 46)
      ..lineTo(70, 20)
      ..cubicTo(70, 7, 91, 7, 91, 20)
      ..lineTo(91, 77)
      ..cubicTo(91, 91, 79, 97, 67, 90)
      ..lineTo(31, 54)
      ..lineTo(31, 80)
      ..cubicTo(31, 94, 10, 94, 10, 80)
      ..lineTo(10, 22)
      ..cubicTo(10, 16, 12, 12, 17, 9)
      ..close();

    canvas.drawPath(path, paint);
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
